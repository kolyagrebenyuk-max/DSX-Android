package com.dsx.android.game

import android.view.KeyEvent
import com.dsx.android.data.DsxRuntime
import com.dsx.android.data.LightbarAnimationMode
import com.dsx.android.protocol.DualSenseOutputState
import com.dsx.android.protocol.TriggerConfig
import com.dsx.android.protocol.TriggerMode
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
    val activeGame: DynamicGameProfile? = null,
    val activeWeapon: GameWeaponPreset? = null,
    val torchFlameEnabled: Boolean = false,
    val survivalInstinctActive: Boolean = false,
    val foregroundPackage: String = "—",
    val lastReaction: String = "Ожидание запуска игры..."
)

object GameProfilesCatalog {

    val tombRaider2013 = DynamicGameProfile(
        id = "tomb_raider_2013",
        title = "Tomb Raider (2013)",
        subtitle = "Feral Interactive • Лук, Пистолет, Дробовик, Автомат + Факел и Инстинкт",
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
                description = "R2: упругое натяжение тетивы + хлёсткий срыв при отпускании • Янтарный свет",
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
 * Real-time Dynamic Game Profile Engine:
 * Automatically reacts to game launches (e.g. Tomb Raider 2013 Android), D-Pad weapon switches,
 * L1 Survival Instinct golden flash, Triangle Ice Axe HD impact, Circle dodge thump,
 * R2 weapon-specific HD recoil/bowstring snap, and flickering Torch Flame LED mode!
 */
object GameProfileEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var torchJob: Job? = null
    private var recoilJob: Job? = null
    private var rifleAutoJob: Job? = null
    private var r2Held = false

    private val _state = MutableStateFlow(GameEngineState())
    val state: StateFlow<GameEngineState> = _state.asStateFlow()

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

    fun onForegroundAppChanged(packageName: String) {
        if (packageName.isBlank() || packageName == _state.value.foregroundPackage) return
        _state.value = _state.value.copy(foregroundPackage = packageName)

        if (!_state.value.autoDetectGame) return

        val matched = GameProfilesCatalog.allGames.firstOrNull { game ->
            game.packageNames.any { pkg -> packageName.equals(pkg, ignoreCase = true) }
        }

        if (matched != null && _state.value.activeGame?.id != matched.id) {
            activateGame(matched, reason = "Автозапуск: ${matched.title}")
        }
    }

    fun activateGame(game: DynamicGameProfile, reason: String = "Активирован профиль: ${game.title}") {
        val defaultWeapon = game.weapons.first()
        _state.value = _state.value.copy(
            activeGame = game,
            activeWeapon = defaultWeapon,
            torchFlameEnabled = false,
            survivalInstinctActive = false,
            lastReaction = reason
        )
        DsxRuntime.shizukuBridge.log("GameEngine: $reason")
        selectWeapon(defaultWeapon, withEquipTick = true)
    }

    fun deactivateGame() {
        stopTorchFlame()
        rifleAutoJob?.cancel()
        recoilJob?.cancel()
        r2Held = false
        _state.value = _state.value.copy(
            activeGame = null,
            activeWeapon = null,
            torchFlameEnabled = false,
            survivalInstinctActive = false,
            lastReaction = "Игровой режим выключен"
        )
        // Reset triggers to soft stock PS5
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
        DsxRuntime.shizukuBridge.log("GameEngine: игровой профиль отключён (курки сброшены)")
    }

    fun selectWeapon(weapon: GameWeaponPreset, withEquipTick: Boolean = true) {
        rifleAutoJob?.cancel()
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

        // Send adaptive triggers + RGB + Player LEDs immediately over Bluetooth 0x31
        val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice
        if (dev != null) {
            val packet = DualSenseOutputState(
                leftTrigger = weapon.leftTrigger,
                rightTrigger = weapon.rightTrigger,
                enableTriggers = true,
                lightbarRed = r,
                lightbarGreen = g,
                lightbarBlue = b,
                enableLightbar = !_state.value.torchFlameEnabled && !_state.value.survivalInstinctActive,
                playerLeds = weapon.playerLeds,
                enablePlayerLeds = true
            )
            DsxRuntime.shizukuBridge.sendDualSenseReport(
                device = dev,
                state = packet,
                transport = DsxRuntime.settings.value.transportMode,
                silent = true
            )
        }
        if (!_state.value.torchFlameEnabled && !_state.value.survivalInstinctActive) {
            DsxRuntime.controllerManager.setNativeLightbarRgb(r, g, b)
        }

        if (withEquipTick && _state.value.dynamicRecoilEnabled) {
            playWeaponEquipFeedback(weapon.recoilStyle)
        }
    }

    fun toggleTorchFlame() {
        if (_state.value.torchFlameEnabled) {
            stopTorchFlame()
        } else {
            startTorchFlame()
        }
    }

    private fun startTorchFlame() {
        stopTorchFlame()
        _state.value = _state.value.copy(
            torchFlameEnabled = true,
            lastReaction = "🔥 Факел: живое мерцание пламени"
        )
        torchJob = scope.launch {
            while (isActive) {
                if (!_state.value.survivalInstinctActive) {
                    val intensity = Random.nextFloat() * 0.55f + 0.45f
                    val r = (255 * intensity).toInt().coerceIn(130, 255)
                    val g = ((55 + Random.nextInt(70)) * intensity).toInt().coerceIn(20, 125)
                    val b = (Random.nextInt(12) * intensity).toInt()
                    applyQuickLightbar(r, g, b)
                }
                delay(Random.nextLong(55, 115))
            }
        }
    }

    private fun stopTorchFlame() {
        torchJob?.cancel()
        torchJob = null
        _state.value = _state.value.copy(torchFlameEnabled = false)
        val w = _state.value.activeWeapon
        if (w != null && !_state.value.survivalInstinctActive) {
            applyQuickLightbar(w.rgb.first, w.rgb.second, w.rgb.third)
        }
    }

    /**
     * Called in real time from DsxGameEngineService (AccessibilityService.onKeyEvent) while
     * the game is in foreground. Never blocks or swallows the game's input!
     */
    fun onGamepadKeyEvent(keyCode: Int, isDown: Boolean) {
        val game = _state.value.activeGame ?: return

        // 1. D-Pad weapon switch (on key down)
        if (isDown) {
            val weaponMatch = game.weapons.firstOrNull { it.dpadKeyCode == keyCode }
            if (weaponMatch != null) {
                selectWeapon(weaponMatch, withEquipTick = true)
                return
            }
        }

        // 2. L1 — Survival Instinct golden glow!
        if (game.supportsSurvivalInstinct && keyCode == KeyEvent.KEYCODE_BUTTON_L1) {
            if (isDown && !_state.value.survivalInstinctActive) {
                _state.value = _state.value.copy(
                    survivalInstinctActive = true,
                    lastReaction = "✨ Инстинкт выживания (L1)"
                )
                applyQuickLightbar(255, 215, 0)
                if (_state.value.dynamicRecoilEnabled) {
                    pulseShort(left = 55, right = 110, ms = 35)
                }
            } else if (!isDown && _state.value.survivalInstinctActive) {
                _state.value = _state.value.copy(survivalInstinctActive = false)
                val w = _state.value.activeWeapon
                if (w != null && !_state.value.torchFlameEnabled) {
                    applyQuickLightbar(w.rgb.first, w.rgb.second, w.rgb.third)
                }
            }
            return
        }

        // 3. Triangle (△) — Ice Axe / Melee crisp steel impact + white flash!
        if (game.supportsMeleeImpact && keyCode == KeyEvent.KEYCODE_BUTTON_Y && isDown) {
            _state.value = _state.value.copy(lastReaction = "⛏️ Удар ледорубом (△)")
            if (_state.value.dynamicRecoilEnabled) {
                scope.launch {
                    applyQuickLightbar(255, 255, 255)
                    DsxRuntime.sendHdRumbleFrame(165, 255)
                    delay(42)
                    DsxRuntime.sendHdRumbleFrame(0, 0)
                    delay(65)
                    val w = _state.value.activeWeapon
                    if (w != null && !_state.value.torchFlameEnabled && !_state.value.survivalInstinctActive) {
                        applyQuickLightbar(w.rgb.first, w.rgb.second, w.rgb.third)
                    }
                }
            }
            return
        }

        // 4. Circle (○) — Dodge / Roll subtle tactile thump
        if (keyCode == KeyEvent.KEYCODE_BUTTON_B && isDown && _state.value.dynamicRecoilEnabled) {
            _state.value = _state.value.copy(lastReaction = "Уклонение / перекат (○)")
            pulseShort(left = 105, right = 40, ms = 32)
            return
        }

        // 5. R2 — Weapon-specific HD recoil & Bowstring Release Snap!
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
                pulseShort(left = 35, right = 60, ms = 25)
            }

            WeaponRecoilStyle.PISTOL_CRISP_SHOT -> {
                _state.value = _state.value.copy(lastReaction = "🔫 Выстрел пистолета!")
                pulseShort(left = 155, right = 255, ms = 36)
            }

            WeaponRecoilStyle.SHOTGUN_HEAVY_BLAST -> {
                _state.value = _state.value.copy(lastReaction = "💥 Залп дробовика!")
                recoilJob?.cancel()
                recoilJob = scope.launch {
                    DsxRuntime.sendHdRumbleFrame(255, 255)
                    delay(68)
                    DsxRuntime.sendHdRumbleFrame(140, 80)
                    delay(45)
                    DsxRuntime.sendHdRumbleFrame(0, 0)
                    // Subtle pump-rack echo click
                    delay(210)
                    DsxRuntime.sendHdRumbleFrame(45, 130)
                    delay(24)
                    DsxRuntime.sendHdRumbleFrame(0, 0)
                }
            }

            WeaponRecoilStyle.RIFLE_AUTO_BURST -> {
                _state.value = _state.value.copy(lastReaction = "🔥 Очередь автомата!")
                rifleAutoJob?.cancel()
                rifleAutoJob = scope.launch {
                    while (isActive && r2Held) {
                        DsxRuntime.sendHdRumbleFrame(145, 245)
                        delay(28)
                        DsxRuntime.sendHdRumbleFrame(20, 0)
                        delay(56)
                    }
                    DsxRuntime.sendHdRumbleFrame(0, 0)
                }
            }
        }
    }

    private fun handleFireReleased(weapon: GameWeaponPreset) {
        rifleAutoJob?.cancel()
        if (weapon.recoilStyle == WeaponRecoilStyle.BOW_RELEASE_SNAP) {
            _state.value = _state.value.copy(lastReaction = "🏹 Срыв тетивы (выстрел стрелы!)")
            pulseShort(left = 95, right = 250, ms = 28)
        } else if (weapon.recoilStyle == WeaponRecoilStyle.RIFLE_AUTO_BURST) {
            DsxRuntime.sendHdRumbleFrame(0, 0)
        }
    }

    private fun playWeaponEquipFeedback(style: WeaponRecoilStyle) {
        recoilJob?.cancel()
        recoilJob = scope.launch {
            when (style) {
                WeaponRecoilStyle.BOW_RELEASE_SNAP -> {
                    DsxRuntime.sendHdRumbleFrame(40, 120); delay(24); DsxRuntime.sendHdRumbleFrame(0, 0)
                }
                WeaponRecoilStyle.PISTOL_CRISP_SHOT -> {
                    DsxRuntime.sendHdRumbleFrame(0, 180); delay(20); DsxRuntime.sendHdRumbleFrame(0, 0)
                    delay(40)
                    DsxRuntime.sendHdRumbleFrame(60, 150); delay(20); DsxRuntime.sendHdRumbleFrame(0, 0)
                }
                WeaponRecoilStyle.SHOTGUN_HEAVY_BLAST -> {
                    DsxRuntime.sendHdRumbleFrame(150, 170); delay(32); DsxRuntime.sendHdRumbleFrame(0, 0)
                    delay(55)
                    DsxRuntime.sendHdRumbleFrame(180, 210); delay(32); DsxRuntime.sendHdRumbleFrame(0, 0)
                }
                WeaponRecoilStyle.RIFLE_AUTO_BURST -> {
                    DsxRuntime.sendHdRumbleFrame(90, 200); delay(22); DsxRuntime.sendHdRumbleFrame(0, 0)
                    delay(35)
                    DsxRuntime.sendHdRumbleFrame(90, 200); delay(22); DsxRuntime.sendHdRumbleFrame(0, 0)
                }
            }
        }
    }

    private fun pulseShort(left: Int, right: Int, ms: Long) {
        recoilJob?.cancel()
        recoilJob = scope.launch {
            DsxRuntime.sendHdRumbleFrame(left, right)
            delay(ms)
            DsxRuntime.sendHdRumbleFrame(0, 0)
        }
    }

    private fun applyQuickLightbar(r: Int, g: Int, b: Int) {
        DsxRuntime.controllerManager.setNativeLightbarRgb(r, g, b)
        val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice ?: return
        val pkt = DualSenseOutputState(
            enableTriggers = false,
            enableRumble = false,
            lightbarRed = r,
            lightbarGreen = g,
            lightbarBlue = b,
            enableLightbar = true
        )
        DsxRuntime.shizukuBridge.sendDualSenseReport(
            device = dev,
            state = pkt,
            transport = DsxRuntime.settings.value.transportMode,
            silent = true
        )
    }
}
