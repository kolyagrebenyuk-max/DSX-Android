package com.dsx.android.game

import android.content.Context
import android.view.KeyEvent
import com.dsx.android.data.DsxRuntime
import com.dsx.android.data.LightbarAnimationMode
import com.dsx.android.protocol.DualSenseOutputState
import com.dsx.android.protocol.TriggerConfig
import com.dsx.android.protocol.TriggerMode
import com.dsx.android.service.DsxForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class WeaponRecoilStyle {
    BOW_RELEASE_SNAP,
    PISTOL_CRISP_SHOT,
    SHOTGUN_HEAVY_BLAST,
    RIFLE_AUTO_BURST
}

data class GameWeaponPreset(
    val id: String,
    val name: String,
    val shortLabel: String,
    val dpadHint: String,
    val dpadKeyCode: Int,
    val description: String,
    val leftTrigger: TriggerConfig,
    val rightTrigger: TriggerConfig,
    val rgb: Triple<Int, Int, Int>,
    val playerLeds: Int,
    val recoilStyle: WeaponRecoilStyle
)

data class DynamicGameProfile(
    val id: String,
    val title: String,
    val subtitle: String,
    val packageNames: List<String>,
    val weapons: List<GameWeaponPreset>,
    val supportsTorchFlame: Boolean = true,
    val supportsSurvivalInstinct: Boolean = true,
    val supportsMeleeImpact: Boolean = true
)

data class GameEngineState(
    val accessibilityEnabled: Boolean = false,
    val overlayVisible: Boolean = false,
    val autoDetectGame: Boolean = true,
    val dynamicRecoilEnabled: Boolean = true,
    /** Periodically re-applies triggers & LEDs every 900ms so in-game rumble/signals cannot reset them! */
    val antiOverwriteGuard: Boolean = true,
    /** Automatically detects D-Pad weapon switches in Tomb Raider via BT getReport or HUD Vision */
    val hudVisionEnabled: Boolean = true,
    /** Optional fallback: Create (Share) button cycles weapons (disabled by default since Create opens the Map in Tomb Raider) */
    val createCyclesWeapon: Boolean = false,
    val btInputPollActive: Boolean = false,
    val dpadTrackerStatus: String = "Ожидание...",
    val activeGame: DynamicGameProfile? = null,
    val activeWeapon: GameWeaponPreset? = null,
    val torchFlameEnabled: Boolean = false,
    val survivalInstinctActive: Boolean = false,
    val foregroundPackage: String = "—",
    val lastKeySeen: String = "—",
    val keepAliveCount: Int = 0,
    val lastReaction: String = "Ожидание запуска игры..."
)

object GameProfilesCatalog {

    val tombRaider2013 = DynamicGameProfile(
        id = "tomb_raider_2013",
        title = "Tomb Raider (2013)",
        subtitle = "Feral Interactive • Лук, Пистолет, Дробовик, Автомат + Анти-сброс",
        packageNames = listOf(
            "com.feralinteractive.tombraider_android",
            "com.feralinteractive.tombraider"
        ),
        weapons = listOf(
            GameWeaponPreset(
                id = "tr_bow",
                name = "Лук Лары",
                shortLabel = "Лук",
                dpadHint = "↑",
                dpadKeyCode = KeyEvent.KEYCODE_DPAD_UP,
                description = "R2: упругая тетива + хлёсткий срыв при отпускании • Янтарный свет",
                leftTrigger = TriggerConfig(TriggerMode.RESISTANCE, startPosition = 35, force = 120),
                rightTrigger = TriggerConfig(TriggerMode.SDK_FEEDBACK, startPosition = 24, force = 230),
                rgb = Triple(255, 145, 25),
                playerLeds = 0x04,
                recoilStyle = WeaponRecoilStyle.BOW_RELEASE_SNAP
            ),
            GameWeaponPreset(
                id = "tr_pistol",
                name = "Пистолет 9мм",
                shortLabel = "Пистолет",
                dpadHint = "↓",
                dpadKeyCode = KeyEvent.KEYCODE_DPAD_DOWN,
                description = "R2: чёткий 2-ступенчатый металлический щелчок спуска + резкая HD-отдача",
                leftTrigger = TriggerConfig(TriggerMode.RESISTANCE, startPosition = 42, force = 170),
                rightTrigger = TriggerConfig(TriggerMode.WEAPON, startPosition = 45, endPosition = 125, force = 255),
                rgb = Triple(79, 195, 247),
                playerLeds = 0x0A,
                recoilStyle = WeaponRecoilStyle.PISTOL_CRISP_SHOT
            ),
            GameWeaponPreset(
                id = "tr_shotgun",
                name = "Дробовик",
                shortLabel = "Дробовик",
                dpadHint = "←",
                dpadKeyCode = KeyEvent.KEYCODE_DPAD_LEFT,
                description = "L2/R2: тяжёлый тугой спуск + мощный двойной HD-удар и эхо помпы",
                leftTrigger = TriggerConfig(TriggerMode.RESISTANCE, startPosition = 20, force = 235),
                rightTrigger = TriggerConfig(TriggerMode.SDK_WEAPON, startPosition = 58, endPosition = 170, force = 255),
                rgb = Triple(255, 69, 0),
                playerLeds = 0x15,
                recoilStyle = WeaponRecoilStyle.SHOTGUN_HEAVY_BLAST
            ),
            GameWeaponPreset(
                id = "tr_rifle",
                name = "Автомат / SMG",
                shortLabel = "Автомат",
                dpadHint = "→",
                dpadKeyCode = KeyEvent.KEYCODE_DPAD_RIGHT,
                description = "R2: механическая вибрация курка 26 Гц + ритмичная HD-отдача очереди",
                leftTrigger = TriggerConfig(TriggerMode.RESISTANCE, startPosition = 36, force = 190),
                rightTrigger = TriggerConfig(TriggerMode.VIBRATION, startPosition = 28, force = 238, frequency = 26),
                rgb = Triple(255, 23, 68),
                playerLeds = 0x1F,
                recoilStyle = WeaponRecoilStyle.RIFLE_AUTO_BURST
            )
        ),
        supportsTorchFlame = true,
        supportsSurvivalInstinct = true,
        supportsMeleeImpact = true
    )

    val allGames: List<DynamicGameProfile> = listOf(tombRaider2013)
}

/**
 * Real-time Dynamic Game Profile Engine (v1.9.1):
 * - Runs an Anti-Overwrite Keep-Alive Guard (every 650 ms) inside the Foreground Service
 *   so native games sending their own hid-playstation rumble/LED packets CANNOT override our
 *   adaptive triggers or Lightbar!
 * - Always embeds active weapon triggers into every game haptic packet so rumble never resets L2/R2.
 * - Supports D-Pad weapon switching, Create-button weapon cycling (when native games consume D-Pad HAT),
 *   L1 Survival Instinct golden glow, Triangle Ice Axe HD impact, Circle dodge thump, R2 dynamic recoil,
 *   and flickering Torch Flame LED mode!
 */
object GameProfileEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var keepAliveJob: Job? = null
    private var btInputPollJob: Job? = null
    private var torchJob: Job? = null
    private var recoilJob: Job? = null
    private var rifleAutoJob: Job? = null
    private var r2Held = false
    private var lastL1DownMs = 0L

    @Volatile
    private var btReportsReceived = 0

    @Volatile
    private var lastBtDpadDir = -1

    @Volatile
    private var lastBtR2Pressed = false

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var currentOverrideRgb: Triple<Int, Int, Int>? = null

    private val _state = MutableStateFlow(GameEngineState())
    val state: StateFlow<GameEngineState> = _state.asStateFlow()

    fun attachContext(context: Context) {
        appContext = context.applicationContext
    }

    fun setAccessibilityEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(accessibilityEnabled = enabled)
    }

    fun setOverlayVisible(visible: Boolean) {
        _state.value = _state.value.copy(overlayVisible = visible)
    }

    fun setAutoDetectGame(enabled: Boolean) {
        _state.value = _state.value.copy(autoDetectGame = enabled)
    }

    fun setDynamicRecoilEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(dynamicRecoilEnabled = enabled)
    }

    fun setAntiOverwriteGuard(enabled: Boolean) {
        _state.value = _state.value.copy(antiOverwriteGuard = enabled)
        if (enabled && _state.value.activeGame != null) {
            ensureKeepAliveLoop()
        } else {
            keepAliveJob?.cancel()
            keepAliveJob = null
        }
    }

    fun setCreateCyclesWeapon(enabled: Boolean) {
        _state.value = _state.value.copy(createCyclesWeapon = enabled)
    }

    fun setHudVisionEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(hudVisionEnabled = enabled)
    }

    fun setDpadTrackerStatus(status: String) {
        if (_state.value.dpadTrackerStatus != status) {
            _state.value = _state.value.copy(dpadTrackerStatus = status)
        }
    }

    /**
     * Engine #2 callback: called by DsxGameEngineService when Tomb Raider's D-Pad Weapon Cross
     * or 4-slot weapon bar reveals a different active weapon on screen!
     */
    fun onHudDetectedWeapon(weaponId: String) {
        val game = _state.value.activeGame ?: return
        if (_state.value.activeWeapon?.id == weaponId) return
        val weapon = game.weapons.firstOrNull { it.id == weaponId } ?: return
        DsxRuntime.shizukuBridge.log("HUD Vision: обнаружено оружие → ${weapon.name} (${weapon.dpadHint})")
        selectWeapon(weapon, withEquipTick = true)
    }

    /**
     * Engine #1 callback: parses raw DualSense Bluetooth Input Report (0x31 78B or 0x01 10B)
     * received via ACTION_REPORT broadcast for real 22 Hz hardware D-Pad & analog R2 in ANY game!
     */
    fun onHardwareBtInputReport(report: ByteArray) {
        val game = _state.value.activeGame ?: return
        if (report.size < 10) return

        val reportId = report[0].toInt() and 0xFF
        val buttons0: Int
        val r2Analog: Int
        when {
            reportId == 0x31 && report.size >= 11 -> {
                // DualSense BT 0x31: [0]=0x31, [1]=tag, [2..5]=sticks, [6]=L2, [7]=R2, [8]=seq, [9]=buttons0
                r2Analog = report[7].toInt() and 0xFF
                buttons0 = report[9].toInt() and 0xFF
            }
            reportId == 0x01 && report.size >= 10 -> {
                // DualSense BT basic 0x01: [0]=0x01, [1..4]=sticks, [5]=buttons0, [8]=L2, [9]=R2
                buttons0 = report[5].toInt() and 0xFF
                r2Analog = report[9].toInt() and 0xFF
            }
            else -> return
        }

        btReportsReceived++
        if (!_state.value.btInputPollActive) {
            _state.value = _state.value.copy(
                btInputPollActive = true,
                dpadTrackerStatus = "BT HID 22 Гц ✓"
            )
            DsxRuntime.shizukuBridge.log("Engine #1 активен: прямой приём D-Pad/R2 через Bluetooth getReport!")
        }

        val dpad = buttons0 and 0x0F // 0=Up, 2=Right, 4=Down, 6=Left, 8+=Neutral
        if (dpad != lastBtDpadDir) {
            lastBtDpadDir = dpad
            val keyCode = when (dpad) {
                0 -> KeyEvent.KEYCODE_DPAD_UP
                2 -> KeyEvent.KEYCODE_DPAD_RIGHT
                4 -> KeyEvent.KEYCODE_DPAD_DOWN
                6 -> KeyEvent.KEYCODE_DPAD_LEFT
                else -> null
            }
            if (keyCode != null) {
                onGamepadKeyEvent(keyCode, true)
            }
        }

        // Also mirror real analog R2 pull threshold (> 45%) for Bowstring tension/release & recoil!
        val r2Now = r2Analog > 115
        if (r2Now != lastBtR2Pressed) {
            lastBtR2Pressed = r2Now
            onGamepadKeyEvent(KeyEvent.KEYCODE_BUTTON_R2, r2Now)
        }
    }

    private fun startBtInputPollProbe() {
        btInputPollJob?.cancel()
        btReportsReceived = 0
        lastBtDpadDir = -1
        lastBtR2Pressed = false
        _state.value = _state.value.copy(btInputPollActive = false, dpadTrackerStatus = "Проверка BT/HUD...")

        DsxRuntime.shizukuBridge.setIncomingInputReportListener { bytes ->
            onHardwareBtInputReport(bytes)
        }

        btInputPollJob = scope.launch {
            var probes = 0
            while (isActive && _state.value.activeGame != null) {
                val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice
                if (dev != null && DsxRuntime.shizukuBridge.status.value.hidHostBound) {
                    val reportId: Byte = if (probes % 2 == 0 || btReportsReceived > 0) 0x31 else 0x01
                    val bufSize = if (reportId == 0x31.toByte()) 78 else 64
                    DsxRuntime.shizukuBridge.requestInputReportSilent(dev, reportId, bufSize)
                    probes++
                    // If OriginOS doesn't deliver ACTION_REPORT after 6 probes (~350 ms), stop polling BT
                    // so we waste ZERO Bluetooth bandwidth and seamlessly use Engine #2 (HUD Vision)!
                    if (probes >= 6 && btReportsReceived == 0) {
                        _state.value = _state.value.copy(
                            btInputPollActive = false,
                            dpadTrackerStatus = if (_state.value.hudVisionEnabled) "HUD Vision (Tomb Raider)" else "Только кнопки/HUD"
                        )
                        DsxRuntime.shizukuBridge.log("BT getReport не присылает отчёты — активен HUD Vision для D-Pad Tomb Raider")
                        break
                    }
                }
                delay(45)
            }
        }
    }

    fun onForegroundAppChanged(packageName: String) {
        if (packageName.isBlank() || packageName == _state.value.foregroundPackage) return
        _state.value = _state.value.copy(foregroundPackage = packageName)

        if (!_state.value.autoDetectGame) return

        val matched = GameProfilesCatalog.allGames.firstOrNull { game ->
            game.packageNames.any { pkg ->
                packageName.equals(pkg, ignoreCase = true) || packageName.contains("tombraider", ignoreCase = true)
            }
        }

        if (matched != null && _state.value.activeGame?.id != matched.id) {
            activateGame(matched, reason = "Автозапуск: ${matched.title}")
        } else if (matched != null && _state.value.activeGame?.id == matched.id) {
            // Re-assert triggers immediately when returning to the game window!
            forceSyncActiveWeapon()
        }
    }

    fun activateGame(game: DynamicGameProfile, reason: String = "Активирован профиль: ${game.title}") {
        // Ensure Foreground Service is running WITHOUT downgrading active MediaProjection!
        appContext?.let { DsxForegroundService.ensureRunning(it) }

        val defaultWeapon = _state.value.activeWeapon?.takeIf { cur -> game.weapons.any { it.id == cur.id } }
            ?: game.weapons.first()

        _state.value = _state.value.copy(
            activeGame = game,
            activeWeapon = defaultWeapon,
            torchFlameEnabled = false,
            survivalInstinctActive = false,
            lastReaction = reason
        )
        DsxRuntime.shizukuBridge.log("GameEngine: $reason")
        selectWeapon(defaultWeapon, withEquipTick = true)
        if (_state.value.antiOverwriteGuard) {
            ensureKeepAliveLoop()
        }
        startBtInputPollProbe()
    }

    fun deactivateGame() {
        keepAliveJob?.cancel()
        keepAliveJob = null
        btInputPollJob?.cancel()
        btInputPollJob = null
        DsxRuntime.shizukuBridge.setIncomingInputReportListener(null)
        stopTorchFlame()
        rifleAutoJob?.cancel()
        recoilJob?.cancel()
        r2Held = false
        currentOverrideRgb = null

        _state.value = _state.value.copy(
            activeGame = null,
            activeWeapon = null,
            btInputPollActive = false,
            dpadTrackerStatus = "Выкл",
            torchFlameEnabled = false,
            survivalInstinctActive = false,
            keepAliveCount = 0,
            lastReaction = "Игровой режим выключен"
        )
        DsxRuntime.updateSettings {
            it.copy(
                leftTrigger = TriggerConfig(TriggerMode.OFF),
                rightTrigger = TriggerConfig(TriggerMode.OFF),
                lightbarRed = 0,
                lightbarGreen = 112,
                lightbarBlue = 209,
                lightbarAnimation = LightbarAnimationMode.STATIC
            )
        }
        DsxRuntime.applyTriggersNow(includeLightbar = true)
        DsxRuntime.controllerManager.setNativeLightbarRgb(0, 112, 209)
        DsxRuntime.shizukuBridge.log("GameEngine: игровой профиль отключён")
    }

    fun cycleNextWeapon() {
        val game = _state.value.activeGame ?: return
        val curIdx = game.weapons.indexOfFirst { it.id == _state.value.activeWeapon?.id }
        val next = game.weapons[(curIdx + 1) % game.weapons.size]
        selectWeapon(next, withEquipTick = true)
    }

    fun selectWeapon(weapon: GameWeaponPreset, withEquipTick: Boolean = true) {
        rifleAutoJob?.cancel()
        recoilJob?.cancel()
        _state.value = _state.value.copy(
            activeWeapon = weapon,
            lastReaction = "Оружие: ${weapon.name} (${weapon.dpadHint})"
        )

        val (r, g, b) = weapon.rgb
        DsxRuntime.updateSettings {
            it.copy(
                leftTrigger = weapon.leftTrigger,
                rightTrigger = weapon.rightTrigger,
                lightbarRed = r,
                lightbarGreen = g,
                lightbarBlue = b,
                playerLeds = weapon.playerLeds,
                lightbarAnimation = LightbarAnimationMode.STATIC
            )
        }

        sendWeaponStatePacket(weapon = weapon, rumbleLeft = null, rumbleRight = null, logPacket = false)

        // Wait 45 ms before sending the equip tick so btif_hh never drops back-to-back packets!
        if (withEquipTick && _state.value.dynamicRecoilEnabled) {
            playWeaponEquipFeedback(weapon)
        }
    }

    fun forceSyncActiveWeapon() {
        val weapon = _state.value.activeWeapon ?: return
        sendWeaponStatePacket(weapon = weapon, rumbleLeft = null, rumbleRight = null, logPacket = false)
        _state.value = _state.value.copy(
            keepAliveCount = _state.value.keepAliveCount + 1
        )
    }

    /**
     * Periodically re-applies the active weapon's triggers + Lightbar every 900 ms so that if
     * Tomb Raider (or Android hid-playstation) sends its own rumble/LED report, our DualSense
     * triggers and Lightbar snap right back — while skipping whenever R2 is held or recoil is firing
     * so WEAPON trigger modes NEVER re-arm mid-pull!
     */
    private fun ensureKeepAliveLoop() {
        if (keepAliveJob?.isActive == true) return
        keepAliveJob = scope.launch {
            while (isActive) {
                delay(900)
                val st = _state.value
                if (!st.antiOverwriteGuard || st.activeGame == null) break
                val weapon = st.activeWeapon ?: continue
                if (r2Held || rifleAutoJob?.isActive == true || recoilJob?.isActive == true) continue
                val ok = sendWeaponStatePacket(weapon = weapon, rumbleLeft = null, rumbleRight = null, logPacket = false)
                if (ok) {
                    _state.value = _state.value.copy(keepAliveCount = _state.value.keepAliveCount + 1)
                }
            }
        }
    }

    /**
     * Single unified DualSense 0x31 sender for GameProfileEngine:
     * ALWAYS includes the active weapon's L2/R2 adaptive triggers + Player LEDs + current RGB
     * so neither game rumble nor our own recoil ticks can EVER erase the trigger resistance!
     */
    private fun sendWeaponStatePacket(
        weapon: GameWeaponPreset,
        rumbleLeft: Int?,
        rumbleRight: Int?,
        logPacket: Boolean
    ): Boolean {
        val rgb = currentOverrideRgb ?: weapon.rgb
        val shouldSetLightbar = !_state.value.torchFlameEnabled || currentOverrideRgb != null

        var sentOk = false
        val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice
        if (dev != null) {
            val sendRumble = rumbleLeft != null && rumbleRight != null
            val scale = DsxRuntime.settings.value.hdMasterStrength.coerceIn(0.2f, 1f)
            val pkt = DualSenseOutputState(
                leftTrigger = weapon.leftTrigger,
                rightTrigger = weapon.rightTrigger,
                enableTriggers = true,
                enableRumble = sendRumble,
                useImprovedHdRumble = true,
                rumbleLeft = if (sendRumble) ((rumbleLeft ?: 0) * scale).toInt().coerceIn(0, 255) else 0,
                rumbleRight = if (sendRumble) ((rumbleRight ?: 0) * scale).toInt().coerceIn(0, 255) else 0,
                lightbarRed = rgb.first,
                lightbarGreen = rgb.second,
                lightbarBlue = rgb.third,
                enableLightbar = shouldSetLightbar,
                playerLeds = weapon.playerLeds,
                enablePlayerLeds = true
            )
            sentOk = DsxRuntime.shizukuBridge.sendDualSenseReport(
                device = dev,
                state = pkt,
                transport = DsxRuntime.settings.value.transportMode,
                silent = !logPacket
            ).isSuccess
        }
        if (shouldSetLightbar && !DsxRuntime.shizukuBridge.status.value.hidHostBound) {
            DsxRuntime.controllerManager.setNativeLightbarRgb(rgb.first, rgb.second, rgb.third)
        } else {
            DsxRuntime.controllerManager.releaseLightsSession()
        }
        return sentOk
    }

    fun toggleTorchFlame() {
        if (_state.value.torchFlameEnabled) stopTorchFlame() else startTorchFlame()
    }

    private fun startTorchFlame() {
        stopTorchFlame()
        _state.value = _state.value.copy(
            torchFlameEnabled = true,
            lastReaction = "🔥 Факел: живое мерцание пламени"
        )
        torchJob = scope.launch {
            while (isActive) {
                if (!_state.value.survivalInstinctActive && currentOverrideRgb == null) {
                    val intensity = Random.nextFloat() * 0.55f + 0.45f
                    val r = (255 * intensity).toInt().coerceIn(130, 255)
                    val g = ((55 + Random.nextInt(70)) * intensity).toInt().coerceIn(20, 125)
                    val b = (Random.nextInt(12) * intensity).toInt()
                    applyQuickLightbarOnly(r, g, b)
                }
                delay(Random.nextLong(65, 125))
            }
        }
    }

    private fun stopTorchFlame() {
        torchJob?.cancel()
        torchJob = null
        _state.value = _state.value.copy(torchFlameEnabled = false)
        forceSyncActiveWeapon()
    }

    fun onGamepadKeyEvent(keyCode: Int, isDown: Boolean) {
        val keyName = KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
        if (isDown) {
            _state.value = _state.value.copy(lastKeySeen = keyName)
        }

        val game = _state.value.activeGame ?: return

        // 1. D-Pad weapon switch (when Android delivers D-Pad as KeyEvent)
        if (isDown) {
            val weaponMatch = game.weapons.firstOrNull { it.dpadKeyCode == keyCode }
            if (weaponMatch != null) {
                selectWeapon(weaponMatch, withEquipTick = true)
                return
            }
        }

        // 2. Fallback weapon cycle on Create (Share) button (works even when native games eat D-Pad HAT!)
        if (isDown && _state.value.createCyclesWeapon && keyCode == KeyEvent.KEYCODE_BUTTON_SELECT) {
            cycleNextWeapon()
            return
        }

        // 3. L1 — Survival Instinct golden glow! (Double-tap L1 toggles Torch Flame!)
        if (game.supportsSurvivalInstinct && keyCode == KeyEvent.KEYCODE_BUTTON_L1) {
            val weapon = _state.value.activeWeapon ?: return
            if (isDown && !_state.value.survivalInstinctActive) {
                val now = System.currentTimeMillis()
                if (game.supportsTorchFlame && (now - lastL1DownMs) in 120L..420L) {
                    lastL1DownMs = 0L
                    toggleTorchFlame()
                    return
                }
                lastL1DownMs = now
                currentOverrideRgb = Triple(255, 215, 0)
                _state.value = _state.value.copy(
                    survivalInstinctActive = true,
                    lastReaction = "✨ Инстинкт выживания (L1)"
                )
                sendWeaponStatePacket(weapon, rumbleLeft = null, rumbleRight = null, logPacket = false)
                if (_state.value.dynamicRecoilEnabled) {
                    pulseWeaponAware(weapon, left = 55, right = 110, ms = 38)
                }
            } else if (!isDown && _state.value.survivalInstinctActive) {
                currentOverrideRgb = null
                _state.value = _state.value.copy(survivalInstinctActive = false)
                sendWeaponStatePacket(weapon, rumbleLeft = null, rumbleRight = null, logPacket = false)
            }
            return
        }

        // 4. Triangle (△) — Ice Axe / Melee crisp steel impact + white flash!
        if (game.supportsMeleeImpact && keyCode == KeyEvent.KEYCODE_BUTTON_Y && isDown) {
            val weapon = _state.value.activeWeapon ?: return
            _state.value = _state.value.copy(lastReaction = "⛏️ Удар ледорубом (△)")
            if (_state.value.dynamicRecoilEnabled) {
                recoilJob?.cancel()
                recoilJob = scope.launch {
                    currentOverrideRgb = Triple(255, 255, 255)
                    sendWeaponStatePacket(weapon, rumbleLeft = 170, rumbleRight = 255, logPacket = false)
                    delay(45)
                    currentOverrideRgb = null
                    sendWeaponStatePacket(weapon, rumbleLeft = 0, rumbleRight = 0, logPacket = false)
                }
            }
            return
        }

        // 5. Circle (○) — Dodge / Roll subtle tactile thump
        if (keyCode == KeyEvent.KEYCODE_BUTTON_B && isDown && _state.value.dynamicRecoilEnabled) {
            val weapon = _state.value.activeWeapon ?: return
            _state.value = _state.value.copy(lastReaction = "Уклонение / перекат (○)")
            pulseWeaponAware(weapon, left = 110, right = 45, ms = 34)
            return
        }

        // 6. R2 — Weapon-specific HD recoil & Bowstring Release Snap!
        if (keyCode == KeyEvent.KEYCODE_BUTTON_R2 && _state.value.dynamicRecoilEnabled) {
            val weapon = _state.value.activeWeapon ?: return
            if (isDown && !r2Held) {
                r2Held = true
                handleFirePressed(weapon)
            } else if (!isDown && r2Held) {
                r2Held = false
                handleFireReleased(weapon)
            }
        }
    }

    private fun handleFirePressed(weapon: GameWeaponPreset) {
        when (weapon.recoilStyle) {
            WeaponRecoilStyle.BOW_RELEASE_SNAP -> {
                _state.value = _state.value.copy(lastReaction = "🏹 Натяжение тетивы...")
                pulseWeaponAware(weapon, left = 35, right = 60, ms = 26)
            }

            WeaponRecoilStyle.PISTOL_CRISP_SHOT -> {
                _state.value = _state.value.copy(lastReaction = "🔫 Выстрел пистолета!")
                pulseWeaponAware(weapon, left = 160, right = 255, ms = 38)
            }

            WeaponRecoilStyle.SHOTGUN_HEAVY_BLAST -> {
                _state.value = _state.value.copy(lastReaction = "💥 Залп дробовика!")
                recoilJob?.cancel()
                recoilJob = scope.launch {
                    sendWeaponStatePacket(weapon, 255, 255, false)
                    delay(70)
                    sendWeaponStatePacket(weapon, 140, 80, false)
                    delay(45)
                    sendWeaponStatePacket(weapon, 0, 0, false)
                    delay(200)
                    sendWeaponStatePacket(weapon, 50, 140, false)
                    delay(28)
                    sendWeaponStatePacket(weapon, 0, 0, false)
                }
            }

            WeaponRecoilStyle.RIFLE_AUTO_BURST -> {
                _state.value = _state.value.copy(lastReaction = "🔥 Очередь автомата!")
                rifleAutoJob?.cancel()
                rifleAutoJob = scope.launch {
                    while (isActive && r2Held) {
                        sendWeaponStatePacket(weapon, 145, 245, false)
                        delay(30)
                        sendWeaponStatePacket(weapon, 20, 0, false)
                        delay(55)
                    }
                    sendWeaponStatePacket(weapon, 0, 0, false)
                }
            }
        }
    }

    private fun handleFireReleased(weapon: GameWeaponPreset) {
        rifleAutoJob?.cancel()
        if (weapon.recoilStyle == WeaponRecoilStyle.BOW_RELEASE_SNAP) {
            _state.value = _state.value.copy(lastReaction = "🏹 Срыв тетивы (выстрел стрелы!)")
            pulseWeaponAware(weapon, left = 100, right = 255, ms = 30)
        } else if (weapon.recoilStyle == WeaponRecoilStyle.RIFLE_AUTO_BURST) {
            sendWeaponStatePacket(weapon, 0, 0, false)
        }
    }

    private fun playWeaponEquipFeedback(weapon: GameWeaponPreset) {
        recoilJob?.cancel()
        recoilJob = scope.launch {
            delay(50) // Keep clean spacing after initial weapon trigger packet!
            when (weapon.recoilStyle) {
                WeaponRecoilStyle.BOW_RELEASE_SNAP -> {
                    sendWeaponStatePacket(weapon, 45, 130, false); delay(28); sendWeaponStatePacket(weapon, 0, 0, false)
                }
                WeaponRecoilStyle.PISTOL_CRISP_SHOT -> {
                    sendWeaponStatePacket(weapon, 0, 185, false); delay(24); sendWeaponStatePacket(weapon, 0, 0, false)
                    delay(45)
                    sendWeaponStatePacket(weapon, 65, 160, false); delay(24); sendWeaponStatePacket(weapon, 0, 0, false)
                }
                WeaponRecoilStyle.SHOTGUN_HEAVY_BLAST -> {
                    sendWeaponStatePacket(weapon, 155, 175, false); delay(34); sendWeaponStatePacket(weapon, 0, 0, false)
                    delay(55)
                    sendWeaponStatePacket(weapon, 185, 215, false); delay(34); sendWeaponStatePacket(weapon, 0, 0, false)
                }
                WeaponRecoilStyle.RIFLE_AUTO_BURST -> {
                    sendWeaponStatePacket(weapon, 95, 205, false); delay(24); sendWeaponStatePacket(weapon, 0, 0, false)
                    delay(40)
                    sendWeaponStatePacket(weapon, 95, 205, false); delay(24); sendWeaponStatePacket(weapon, 0, 0, false)
                }
            }
        }
    }

    private fun pulseWeaponAware(weapon: GameWeaponPreset, left: Int, right: Int, ms: Long) {
        recoilJob?.cancel()
        recoilJob = scope.launch {
            sendWeaponStatePacket(weapon, left, right, false)
            delay(ms)
            sendWeaponStatePacket(weapon, 0, 0, false)
        }
    }

    private fun applyQuickLightbarOnly(r: Int, g: Int, b: Int) {
        val weapon = _state.value.activeWeapon
        val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice
        if (dev != null && DsxRuntime.shizukuBridge.status.value.hidHostBound) {
            DsxRuntime.controllerManager.releaseLightsSession()
            val pkt = DualSenseOutputState(
                leftTrigger = weapon?.leftTrigger ?: TriggerConfig(),
                rightTrigger = weapon?.rightTrigger ?: TriggerConfig(),
                enableTriggers = weapon != null,
                enableRumble = false,
                lightbarRed = r,
                lightbarGreen = g,
                lightbarBlue = b,
                enableLightbar = true,
                playerLeds = weapon?.playerLeds ?: 0x04,
                enablePlayerLeds = weapon != null
            )
            DsxRuntime.shizukuBridge.sendDualSenseReport(
                device = dev,
                state = pkt,
                transport = DsxRuntime.settings.value.transportMode,
                silent = true
            )
        } else {
            DsxRuntime.controllerManager.setNativeLightbarRgb(r, g, b)
        }
    }
}
