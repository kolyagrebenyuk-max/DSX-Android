package com.dsx.android.data

import android.content.Context
import android.graphics.Color
import com.dsx.android.bluetooth.HidTransportMode
import com.dsx.android.bluetooth.ShizukuHidHostBridge
import com.dsx.android.controller.AudioHapticPreset
import com.dsx.android.controller.DualSenseAudioManager
import com.dsx.android.controller.DualSenseControllerManager
import com.dsx.android.controller.GamepadInputState
import com.dsx.android.controller.HapticDriverMode
import com.dsx.android.game.GameProfileEngine
import com.dsx.android.protocol.AudioOutputRoute
import com.dsx.android.protocol.DualSenseOutputState
import com.dsx.android.protocol.MicInputSource
import com.dsx.android.protocol.MuteLedMode
import com.dsx.android.protocol.TriggerConfig
import com.dsx.android.service.DsxForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class LightbarAnimationMode(val titleRu: String) {
    STATIC("Статичный"),
    RAINBOW("Радуга"),
    BREATHING("Дыхание"),
    BATTERY("По батарее")
}

data class DsxSettings(
    val leftTrigger: TriggerConfig = TriggerConfig(),
    val rightTrigger: TriggerConfig = TriggerConfig(),
    val transportMode: HidTransportMode = HidTransportMode.SEND_DATA,
    val lightbarRed: Int = 0,
    val lightbarGreen: Int = 140,
    val lightbarBlue: Int = 255,
    val lightbarAnimation: LightbarAnimationMode = LightbarAnimationMode.STATIC,
    val playerLeds: Int = 0x04,
    val sendRgbViaShizukuAlso: Boolean = true,
    val audioHapticsEnabled: Boolean = false,
    val audioSensitivity: Float = 1.6f,
    val audioThreshold: Float = 0.06f,
    val hapticDriverMode: HapticDriverMode = HapticDriverMode.HD_BT_0X31,
    val audioHapticPreset: AudioHapticPreset = AudioHapticPreset.SHOOTER,
    val hdMasterStrength: Float = 1.0f,
    // Speaker, Headphone, Mic & Mute LED settings
    val speakerVolume: Int = 100, // 0x64 = Sony max clean speaker level
    val speakerPreampGain: Int = 2, // 0..7 hardware preamp
    val headphoneVolume: Int = 127,
    val micVolume: Int = 48,
    val micMuted: Boolean = false,
    val micInputSource: MicInputSource = MicInputSource.INTERNAL,
    val muteLedMode: MuteLedMode = MuteLedMode.OFF,
    val audioOutputRoute: AudioOutputRoute = AudioOutputRoute.SPEAKER,
    val btSpeakerStreamEnabled: Boolean = false,
    val btSpeakerWithHaptics: Boolean = true,
    val btSpeakerUseHeadsetJack: Boolean = false,
    val btSpeakerSoftwareGain: Float = 1.2f,
    /** Optional background keep-alive (disabled by default so adaptive triggers never re-arm mid-pull) */
    val backgroundKeepAliveEnabled: Boolean = false,
    val backgroundServiceRunning: Boolean = false,
    val fgsStatusText: String = "Ожидание..."
)

object DsxRuntime {

    @Volatile
    private var initialized = false

    lateinit var appContext: Context
        private set

    lateinit var controllerManager: DualSenseControllerManager
        private set

    lateinit var shizukuBridge: ShizukuHidHostBridge
        private set

    lateinit var audioManager: DualSenseAudioManager
        private set

    private lateinit var profileStorage: ProfileStorage

    private val _settings = MutableStateFlow(DsxSettings())
    val settings: StateFlow<DsxSettings> = _settings.asStateFlow()

    private val _profiles = MutableStateFlow<List<DsxProfile>>(BuiltInProfiles.list)
    val profiles: StateFlow<List<DsxProfile>> = _profiles.asStateFlow()

    private val _activeProfileId = MutableStateFlow<String?>("ps5_stock")
    val activeProfileId: StateFlow<String?> = _activeProfileId.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f to 0f)
    val audioLevel: StateFlow<Pair<Float, Float>> = _audioLevel.asStateFlow()

    private val _gamepadInput = MutableStateFlow(GamepadInputState())
    val gamepadInput: StateFlow<GamepadInputState> = _gamepadInput.asStateFlow()

    fun updateGamepadInput(transform: (GamepadInputState) -> GamepadInputState) {
        _gamepadInput.value = transform(_gamepadInput.value)
    }

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appCtx = context.applicationContext
            appContext = appCtx
            controllerManager = DualSenseControllerManager(appCtx)
            shizukuBridge = ShizukuHidHostBridge(appCtx)
            audioManager = DualSenseAudioManager(appCtx)
            GameProfileEngine.attachContext(appCtx)
            profileStorage = ProfileStorage(appCtx)
            val custom = profileStorage.loadCustomProfiles()
            _profiles.value = BuiltInProfiles.list + custom
            controllerManager.start()
            shizukuBridge.start()
            audioManager.scanUsbAudioDevices()
            initialized = true
        }
    }

    fun updateSettings(transform: (DsxSettings) -> DsxSettings) {
        _settings.value = transform(_settings.value)
    }

    fun updateAudioMeter(bass: Float, high: Float) {
        _audioLevel.value = bass to high
    }

    fun applyProfile(context: Context, profile: DsxProfile): Result<String> {
        _activeProfileId.value = profile.id
        _settings.value = _settings.value.copy(
            leftTrigger = profile.leftTrigger,
            rightTrigger = profile.rightTrigger,
            lightbarRed = profile.lightbarRed,
            lightbarGreen = profile.lightbarGreen,
            lightbarBlue = profile.lightbarBlue,
            lightbarAnimation = profile.lightbarAnimation,
            playerLeds = profile.playerLeds,
            audioSensitivity = profile.audioSensitivity,
            audioThreshold = profile.audioThreshold
        )

        if (!shizukuBridge.status.value.hidHostBound) {
            controllerManager.setNativeLightbarRgb(
                profile.lightbarRed,
                profile.lightbarGreen,
                profile.lightbarBlue
            )
        } else {
            controllerManager.releaseLightsSession()
        }

        // Always ensure Foreground Service is running WITHOUT downgrading active MediaProjection!
        DsxForegroundService.ensureRunning(context)

        shizukuBridge.log("Применён профиль: ${profile.name}")
        return applyTriggersNow(includeLightbar = true)
    }

    fun saveCurrentAsProfile(name: String, subtitle: String): DsxProfile {
        val s = _settings.value
        val colorInt = Color.rgb(s.lightbarRed, s.lightbarGreen, s.lightbarBlue)
        val accentHex = (0xFF000000L or (colorInt.toLong() and 0x00FFFFFFL))
        val newProfile = DsxProfile(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = name.trim().ifEmpty { "Мой профиль" },
            subtitle = subtitle.trim().ifEmpty {
                "L2: ${s.leftTrigger.mode.titleRu} • R2: ${s.rightTrigger.mode.titleRu}"
            },
            category = ProfileCategory.CUSTOM,
            accentHex = accentHex,
            isBuiltIn = false,
            leftTrigger = s.leftTrigger,
            rightTrigger = s.rightTrigger,
            lightbarRed = s.lightbarRed,
            lightbarGreen = s.lightbarGreen,
            lightbarBlue = s.lightbarBlue,
            lightbarAnimation = s.lightbarAnimation,
            playerLeds = s.playerLeds,
            audioSensitivity = s.audioSensitivity,
            audioThreshold = s.audioThreshold
        )
        val updatedCustom = _profiles.value.filter { !it.isBuiltIn } + newProfile
        profileStorage.saveCustomProfiles(updatedCustom)
        _profiles.value = BuiltInProfiles.list + updatedCustom
        _activeProfileId.value = newProfile.id
        shizukuBridge.log("Сохранён свой профиль: ${newProfile.name}")
        return newProfile
    }

    fun deleteCustomProfile(profileId: String) {
        val updatedCustom = _profiles.value.filter { !it.isBuiltIn && it.id != profileId }
        profileStorage.saveCustomProfiles(updatedCustom)
        _profiles.value = BuiltInProfiles.list + updatedCustom
        if (_activeProfileId.value == profileId) {
            _activeProfileId.value = null
        }
        shizukuBridge.log("Удалён профиль $profileId")
    }

    fun applyTriggersNow(includeLightbar: Boolean = _settings.value.sendRgbViaShizukuAlso): Result<String> {
        val dev = controllerManager.deviceInfo.value.bluetoothDevice
        if (dev == null) {
            shizukuBridge.log("Нет спаренного Bluetooth DualSense для отправки триггеров")
            return Result.failure(IllegalStateException("Bluetooth DualSense не выбран/не спарен"))
        }

        val s = _settings.value
        val packetState = DualSenseOutputState(
            leftTrigger = s.leftTrigger,
            rightTrigger = s.rightTrigger,
            enableTriggers = true,
            lightbarRed = s.lightbarRed,
            lightbarGreen = s.lightbarGreen,
            lightbarBlue = s.lightbarBlue,
            enableLightbar = includeLightbar,
            playerLeds = s.playerLeds,
            enablePlayerLeds = includeLightbar
        )
        return shizukuBridge.sendDualSenseReport(dev, packetState, s.transportMode)
    }

    fun applyLightbarColor(r: Int, g: Int, b: Int, silent: Boolean = false) {
        val dev = controllerManager.deviceInfo.value.bluetoothDevice
        val useDirect0x31 = dev != null && shizukuBridge.status.value.hidHostBound && _settings.value.sendRgbViaShizukuAlso
        if (useDirect0x31 && dev != null) {
            controllerManager.releaseLightsSession()
            val s = _settings.value
            val packetState = DualSenseOutputState(
                leftTrigger = s.leftTrigger,
                rightTrigger = s.rightTrigger,
                enableTriggers = true,
                lightbarRed = r,
                lightbarGreen = g,
                lightbarBlue = b,
                enableLightbar = true,
                playerLeds = s.playerLeds,
                enablePlayerLeds = true
            )
            shizukuBridge.sendDualSenseReport(dev, packetState, s.transportMode, silent = silent)
        } else {
            controllerManager.setNativeLightbarRgb(r, g, b)
        }
    }

    /**
     * Silent background keep-alive pulse: re-asserts active triggers, RGB & Player LEDs via 0x31
     * so minimizing DSX or switching into a fullscreen game NEVER resets DualSense state!
     */
    fun sendBackgroundKeepAliveFrame(): Result<String> {
        val dev = controllerManager.deviceInfo.value.bluetoothDevice
            ?: return Result.failure(IllegalStateException("Нет BT DualSense"))
        if (!shizukuBridge.status.value.hidHostBound) {
            shizukuBridge.bindBluetoothHidHostProxy()
            return Result.failure(IllegalStateException("HidHost переподключается"))
        }
        val s = _settings.value
        val packetState = DualSenseOutputState(
            leftTrigger = s.leftTrigger,
            rightTrigger = s.rightTrigger,
            enableTriggers = true,
            enableRumble = false,
            lightbarRed = s.lightbarRed,
            lightbarGreen = s.lightbarGreen,
            lightbarBlue = s.lightbarBlue,
            enableLightbar = (s.lightbarAnimation == LightbarAnimationMode.STATIC),
            playerLeds = s.playerLeds,
            enablePlayerLeds = true,
            enableMuteLed = true,
            muteLed = s.muteLedMode.byteValue
        )
        return shizukuBridge.sendDualSenseReport(dev, packetState, s.transportMode, silent = true)
    }

    /**
     * Quick diagnostic pulse triggered from the Floating Mini-HUD while DSX is minimized
     * so the user can immediately confirm whether Bluetooth 0x31 works in the background!
     */
    fun sendBackgroundDiagnosticPulse(): Result<String> {
        val dev = controllerManager.deviceInfo.value.bluetoothDevice
            ?: return Result.failure(IllegalStateException("DualSense BT не найден"))
        val s = _settings.value
        val packetState = DualSenseOutputState(
            leftTrigger = s.leftTrigger,
            rightTrigger = s.rightTrigger,
            enableTriggers = true,
            enableRumble = true,
            useImprovedHdRumble = true,
            rumbleLeft = 140,
            rumbleRight = 210,
            lightbarRed = s.lightbarRed,
            lightbarGreen = s.lightbarGreen,
            lightbarBlue = s.lightbarBlue,
            enableLightbar = true,
            playerLeds = s.playerLeds,
            enablePlayerLeds = true
        )
        val res = shizukuBridge.sendDualSenseReport(dev, packetState, s.transportMode, silent = false)
        if (res.isSuccess) {
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                val stopState = packetState.copy(rumbleLeft = 0, rumbleRight = 0)
                shizukuBridge.sendDualSenseReport(dev, stopState, s.transportMode, silent = true)
            }, 95L)
        }
        return res
    }

    fun applyAudioControlsNow(): Result<String> {
        val s = _settings.value
        // If connected over USB, also send USB 0x02 speaker unmute report!
        if (audioManager.usbHelper.findUsbDualSense() != null) {
            audioManager.usbHelper.sendUsbSpeakerUnmute(
                speakerVolume = s.speakerVolume,
                headphoneVolume = s.headphoneVolume,
                micVolume = s.micVolume,
                micMuted = s.micMuted,
                route = s.audioOutputRoute
            )
        }
        val dev = controllerManager.deviceInfo.value.bluetoothDevice
        if (dev == null) {
            shizukuBridge.log("Нет спаренного Bluetooth DualSense для отправки аудио-настроек")
            return Result.failure(IllegalStateException("DualSense не подключён по BT"))
        }
        val packetState = DualSenseOutputState(
            enableTriggers = false,
            enableRumble = false,
            enableAudioControl = true,
            headphoneVolume = s.headphoneVolume,
            speakerVolume = s.speakerVolume,
            speakerPreampGain = s.speakerPreampGain,
            micVolume = s.micVolume,
            micMuted = s.micMuted,
            micInputSource = s.micInputSource,
            audioOutputRoute = s.audioOutputRoute,
            enableMuteLed = true,
            muteLed = s.muteLedMode.byteValue
        )
        return shizukuBridge.sendDualSenseReport(dev, packetState, s.transportMode)
    }

    /**
     * Drives DualSense voice-coil actuators directly via 0x31 HD Rumble Emulation (valid_flag2 = 0x04)
     * without disturbing active L2/R2 adaptive trigger settings!
     */
    fun sendHdRumbleFrame(left: Int, right: Int) {
        val s = _settings.value
        val scale = s.hdMasterStrength.coerceIn(0f, 1f)
        val scaledL = (left * scale).toInt().coerceIn(0, 255)
        val scaledR = (right * scale).toInt().coerceIn(0, 255)

        val dev = controllerManager.deviceInfo.value.bluetoothDevice
        val canUse0x31 = dev != null && shizukuBridge.status.value.hidHostBound

        if (s.hapticDriverMode != HapticDriverMode.ANDROID_NATIVE && canUse0x31 && dev != null) {
            val packetState = DualSenseOutputState(
                enableTriggers = false,
                enableRumble = true,
                useImprovedHdRumble = (s.hapticDriverMode == HapticDriverMode.HD_BT_0X31),
                rumbleLeft = scaledL,
                rumbleRight = scaledR,
                hapticPowerReduction = 0
            )
            shizukuBridge.sendDualSenseReport(
                device = dev,
                state = packetState,
                transport = s.transportMode,
                silent = true
            )
        } else {
            if (scaledL == 0 && scaledR == 0) {
                controllerManager.stopRumble()
            } else {
                controllerManager.pulseRumble(scaledL, scaledR, durationMs = 45L)
            }
        }
    }
}
