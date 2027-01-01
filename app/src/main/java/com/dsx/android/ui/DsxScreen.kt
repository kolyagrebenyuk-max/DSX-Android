package com.dsx.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dsx.android.bluetooth.HidTransportMode
import com.dsx.android.bluetooth.ShizukuBridgeStatus
import com.dsx.android.controller.AudioHapticPreset
import com.dsx.android.controller.BluetoothAudioHub
import com.dsx.android.controller.BluetoothSpeaker0x36Engine
import com.dsx.android.controller.BtSoundEffect
import com.dsx.android.controller.BtSpeakerTestMode
import com.dsx.android.controller.DualSenseDeviceInfo
import com.dsx.android.controller.GamepadInputState
import com.dsx.android.controller.HapticDriverMode
import com.dsx.android.controller.HdHapticPattern
import com.dsx.android.controller.HdHapticsEngine
import com.dsx.android.controller.Wave0x32Demo
import com.dsx.android.controller.WaveHaptics0x32Engine
import com.dsx.android.data.DsxProfile
import com.dsx.android.data.DsxRuntime
import com.dsx.android.data.DsxSettings
import com.dsx.android.data.LightbarAnimationMode
import com.dsx.android.data.OnboardingPrefs
import com.dsx.android.data.ProfileCategory
import com.dsx.android.game.GameProfileEngine
import com.dsx.android.game.GameProfilesCatalog
import com.dsx.android.protocol.AudioOutputRoute
import com.dsx.android.protocol.MicInputSource
import com.dsx.android.protocol.MuteLedMode
import com.dsx.android.protocol.TriggerMode
import com.dsx.android.service.DsxForegroundService
import com.dsx.android.service.GameOverlayManager
import com.dsx.android.ui.components.DualSenseVisualizer
import com.dsx.android.ui.components.PlayStationSymbolsLogo
import com.dsx.android.ui.components.Ps5AnimatedBackdrop
import com.dsx.android.ui.components.Ps5BatteryPill
import com.dsx.android.ui.components.Ps5FloatingControlDock
import com.dsx.android.ui.components.Ps5GlassCard
import com.dsx.android.ui.components.Ps5NavItem
import com.dsx.android.ui.components.Ps5PrimaryPillButton
import com.dsx.android.ui.components.Ps5SecondaryPillButton
import com.dsx.android.ui.components.TriggerForceCurveGraph
import com.dsx.android.ui.theme.Ps5Amber
import com.dsx.android.ui.theme.Ps5Blue
import com.dsx.android.ui.theme.Ps5BlueBright
import com.dsx.android.ui.theme.Ps5Error
import com.dsx.android.ui.theme.Ps5FocusWhite
import com.dsx.android.ui.theme.Ps5GlassBorder
import com.dsx.android.ui.theme.Ps5GlassElevated
import com.dsx.android.ui.theme.Ps5GlowCyan
import com.dsx.android.ui.theme.Ps5Success
import com.dsx.android.ui.theme.Ps5TextOnWhite
import com.dsx.android.ui.theme.Ps5TextPrimary
import com.dsx.android.ui.theme.Ps5TextSecondary
import kotlin.math.roundToInt

@Composable
fun DsxMainScreen(
    onRequestPermissions: () -> Unit,
    onRequestAudioHaptics: () -> Unit,
    onRequestHudVision: () -> Unit = {},
    onPickAudioFile: () -> Unit = {}
) {
    val context = LocalContext.current
    val deviceInfo by DsxRuntime.controllerManager.deviceInfo.collectAsState()
    val shizukuStatus by DsxRuntime.shizukuBridge.status.collectAsState()
    val settings by DsxRuntime.settings.collectAsState()
    val profiles by DsxRuntime.profiles.collectAsState()
    val activeProfileId by DsxRuntime.activeProfileId.collectAsState()
    val audioLevel by DsxRuntime.audioLevel.collectAsState()
    val gamepadInput by DsxRuntime.gamepadInput.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var onboardingDone by remember { mutableStateOf(OnboardingPrefs.isCompleted(context)) }
    var launchReplayDemo by remember { mutableStateOf(false) }

    if (!onboardingDone || launchReplayDemo) {
        FirstRunExperienceRoot(
            startDirectlyInDemo = launchReplayDemo,
            onRequestRuntimePermissions = onRequestPermissions,
            onFinishAll = {
                OnboardingPrefs.setCompleted(context, true)
                onboardingDone = true
                launchReplayDemo = false
            }
        )
        return
    }

    val navItems = remember {
        listOf(
            Ps5NavItem("Профили", Icons.Default.Style),
            Ps5NavItem("Курки", Icons.Default.Tune),
            Ps5NavItem("Звук/RGB", Icons.Default.Lightbulb),
            Ps5NavItem("Вибро", Icons.Default.GraphicEq),
            Ps5NavItem("Система", Icons.Default.BugReport)
        )
    }

    if (showSaveDialog) {
        SaveProfileDialog(
            onDismiss = { showSaveDialog = false },
            onSave = { name, subtitle ->
                DsxRuntime.saveCurrentAsProfile(name, subtitle)
                showSaveDialog = false
                Toast.makeText(context, "Профиль «$name» сохранён", Toast.LENGTH_SHORT).show()
            }
        )
    }

    val liveRgbAccent = Color(
        red = settings.lightbarRed.coerceIn(0, 255),
        green = settings.lightbarGreen.coerceIn(0, 255),
        blue = settings.lightbarBlue.coerceIn(0, 255)
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // Signature PlayStation 5 Animated Aurora & Golden Bokeh Backdrop
        Ps5AnimatedBackdrop(accentColor = liveRgbAccent)

        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                Ps5FloatingControlDock(
                    items = navItems,
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Ps5TopStatusBar(
                    deviceInfo = deviceInfo,
                    shizukuStatus = shizukuStatus,
                    onRefresh = {
                        DsxRuntime.controllerManager.scanControllers()
                        DsxRuntime.shizukuBridge.refreshShizukuState()
                        DsxRuntime.shizukuBridge.bindBluetoothHidHostProxy()
                    },
                    onGrantShizuku = { DsxRuntime.shizukuBridge.requestShizukuPermission() },
                    onRequestPermissions = onRequestPermissions
                )

                Spacer(Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when (selectedTab) {
                        0 -> ProfilesTab(
                            context = context,
                            deviceInfo = deviceInfo,
                            shizukuStatus = shizukuStatus,
                            settings = settings,
                            profiles = profiles,
                            activeProfileId = activeProfileId,
                            gamepadInput = gamepadInput,
                            onRequestHudVision = onRequestHudVision,
                            onOpenSaveDialog = { showSaveDialog = true }
                        )
                        1 -> TriggersTab(
                            settings = settings,
                            shizukuStatus = shizukuStatus,
                            liveL2 = gamepadInput.l2,
                            liveR2 = gamepadInput.r2,
                            onOpenSaveDialog = { showSaveDialog = true }
                        )
                        2 -> LightbarAndAudioTab(
                            context = context,
                            settings = settings,
                            deviceInfo = deviceInfo,
                            gamepadInput = gamepadInput,
                            onRequestAudioHaptics = onRequestAudioHaptics,
                            onPickAudioFile = onPickAudioFile
                        )
                        3 -> HapticsTab(
                            context = context,
                            settings = settings,
                            audioLevel = audioLevel,
                            onRequestAudioHaptics = onRequestAudioHaptics
                        )
                        4 -> DiagnosticsTab(
                            context = context,
                            deviceInfo = deviceInfo,
                            shizukuStatus = shizukuStatus,
                            settings = settings,
                            gamepadInput = gamepadInput,
                            onLaunchAstroDemo = { launchReplayDemo = true },
                            onRestartSetupWizard = {
                                OnboardingPrefs.setCompleted(context, false)
                                onboardingDone = false
                                launchReplayDemo = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Ps5TopStatusBar(
    deviceInfo: DualSenseDeviceInfo,
    shizukuStatus: ShizukuBridgeStatus,
    onRefresh: () -> Unit,
    onGrantShizuku: () -> Unit,
    onRequestPermissions: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayStationSymbolsLogo()
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "DSX",
                    color = Color.White,
                    fontWeight = FontWeight.Light,
                    fontSize = 17.sp,
                    letterSpacing = 2.sp
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (deviceInfo.isConnected) Ps5GlowCyan else Ps5Amber)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (deviceInfo.isConnected) deviceInfo.name else "Подключи DualSense по Bluetooth",
                    color = Ps5TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Ps5BatteryPill(percent = deviceInfo.batteryPercent)
        Spacer(Modifier.width(6.dp))

        val hidReady = shizukuStatus.hidHostBound
        val pillColor = if (hidReady) Ps5GlowCyan else Ps5Amber
        val pillText = when {
            shizukuStatus.shizukuPermissionGranted && hidReady -> "Shizuku"
            hidReady -> "BT HID"
            shizukuStatus.shizukuAvailable -> "Выдать"
            else -> "HID..."
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.dp, pillColor.copy(alpha = 0.55f), RoundedCornerShape(50))
                .clickable {
                    if (shizukuStatus.shizukuAvailable && !shizukuStatus.shizukuPermissionGranted) {
                        onGrantShizuku()
                    } else {
                        onRequestPermissions()
                        onRefresh()
                    }
                }
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(pillColor)
            )
            Spacer(Modifier.width(5.dp))
            Text(pillText, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }

        Spacer(Modifier.width(4.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.07f))
                .border(1.dp, Ps5GlassBorder, CircleShape)
                .clickable(onClick = onRefresh)
        ) {
            Icon(Icons.Default.Refresh, contentDescription = "Обновить", tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ProfilesTab(
    context: Context,
    deviceInfo: DualSenseDeviceInfo,
    shizukuStatus: ShizukuBridgeStatus,
    settings: DsxSettings,
    profiles: List<DsxProfile>,
    activeProfileId: String?,
    gamepadInput: GamepadInputState,
    onRequestHudVision: () -> Unit,
    onOpenSaveDialog: () -> Unit
) {
    var showGamesSection by remember { mutableStateOf(true) }
    var selectedCategory by remember { mutableStateOf(ProfileCategory.ALL) }
    val gameState by GameProfileEngine.state.collectAsState()

    val filtered = remember(profiles, selectedCategory) {
        if (selectedCategory == ProfileCategory.ALL) profiles
        else profiles.filter { it.category == selectedCategory }
    }

    val powerManager = remember(context) { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    var batteryIgnored by remember { mutableStateOf(powerManager.isIgnoringBatteryOptimizations(context.packageName)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // OriginOS / Android Background Protection & Live Health Banner
        if (!batteryIgnored || !settings.backgroundServiceRunning || shizukuStatus.backgroundBlockedByOs || shizukuStatus.lastTxOk == false) {
            Ps5GlassCard(focused = true, paddingDp = 12) {
                Text(
                    if (shizukuStatus.backgroundBlockedByOs) "OriginOS заблокировал BT в фоне!" else "Защита работы в фоне (OriginOS / Android)",
                    color = if (shizukuStatus.backgroundBlockedByOs || shizukuStatus.lastTxOk == false) Ps5Error else Ps5Amber,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    when {
                        shizukuStatus.backgroundBlockedByOs ->
                            "Система отклонила пакет 0x31 после сворачивания без привилегий. Включи Shizuku (кнопка вверху) для полного обхода!"
                        !shizukuStatus.lastTxError.isNullOrBlank() ->
                            "Последняя ошибка BT: ${shizukuStatus.lastTxError}"
                        else ->
                            "Для iQOO OriginOS: 1) Батарея → Высокое потребление в фоне  2) Автозапуск → ВКЛ  3) Поставь замок 🔒 на DSX в недавних!"
                    },
                    color = Ps5TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    if (!batteryIgnored) {
                        Ps5SecondaryPillButton(
                            text = "Батарея (Без огр.)",
                            selected = true,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                runCatching {
                                    val intent = Intent(
                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Uri.parse("package:${context.packageName}")
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    context.startActivity(intent)
                                }.onFailure {
                                    context.startActivity(
                                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                                batteryIgnored = powerManager.isIgnoringBatteryOptimizations(context.packageName)
                            }
                        )
                    }
                    Ps5SecondaryPillButton(
                        text = "OriginOS фон",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            runCatching {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            }
                        }
                    )
                }
            }
        }

        // Hero PlayStation 5 DualSense Live Hardware Tester Card
        Ps5GlassCard(focused = deviceInfo.isConnected, paddingDp = 12) {
            DualSenseVisualizer(
                lightbarColor = Color(settings.lightbarRed, settings.lightbarGreen, settings.lightbarBlue),
                animationMode = settings.lightbarAnimation,
                playerLedsMask = settings.playerLeds,
                muteLedMode = settings.muteLedMode,
                leftTrigger = settings.leftTrigger,
                rightTrigger = settings.rightTrigger,
                input = gamepadInput,
                isConnected = deviceInfo.isConnected,
                showFullTesterHud = true
            )
        }

        // PS5 Switcher: Dynamic Game Profiles (Tomb Raider 2013!) | General Presets
        Ps5SegmentRow(
            leftTitle = "Игры (Динамика)",
            leftSub = gameState.activeGame?.title ?: "Tomb Raider 2013",
            rightTitle = "Общие профили",
            rightSub = "${profiles.size} пресетов",
            rightSelected = !showGamesSection,
            onSelectLeft = { showGamesSection = true },
            onSelectRight = { showGamesSection = false }
        )

        if (showGamesSection) {
            val tr = GameProfilesCatalog.tombRaider2013
            val trActive = gameState.activeGame?.id == tr.id

            // Tomb Raider (2013) Dynamic Profile Hero Card
            Ps5GlassCard(focused = trActive) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(tr.subtitle, color = Ps5TextSecondary, fontSize = 11.sp)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (trActive) Ps5Success.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.10f))
                            .border(1.dp, if (trActive) Ps5Success else Ps5GlassBorder, RoundedCornerShape(50))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            if (trActive) "АКТИВЕН" else "ANDROID",
                            color = if (trActive) Ps5Success else Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Ps5PrimaryPillButton(
                    text = if (trActive) "Выключить режим Tomb Raider" else "Запустить профиль Tomb Raider 2013",
                    isDanger = trActive,
                    onClick = {
                        if (trActive) GameProfileEngine.deactivateGame()
                        else GameProfileEngine.activateGame(tr)
                    }
                )

                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Реакция: ${gameState.lastReaction}",
                    color = Ps5GlowCyan,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "D-Pad трекер: ${gameState.dpadTrackerStatus} • Кнопка: ${gameState.lastKeySeen}",
                    color = Ps5TextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 4 Dynamic Weapons (D-Pad ↑ ↓ ← →)
            Ps5GlassCard {
                Text("Оружие Лары (авто-смена по крестовине D-Pad)", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Нажимай ↑ ↓ ← → на геймпаде или выбирай здесь — курки L2/R2, цвет Lightbar и HD-отдача перестраиваются под каждое оружие!",
                    color = Ps5TextSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(10.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tr.weapons.chunked(2).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            rowItems.forEach { weapon ->
                                val isCurrent = gameState.activeWeapon?.id == weapon.id && trActive
                                Ps5ActionTile(
                                    title = "${weapon.dpadHint}  ${weapon.name}",
                                    subtitle = weapon.description,
                                    active = isCurrent,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (!trActive) GameProfileEngine.activateGame(tr)
                                        GameProfileEngine.selectWeapon(weapon, withEquipTick = true)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Special Tomb Raider Immersion Reactions (Torch Flame, Survival Instinct, Ice Axe, Overlay)
            Ps5GlassCard {
                Text("Эффекты погружения Tomb Raider", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))

                Ps5PrimaryPillButton(
                    text = if (gameState.hudVisionActive) "Выключить авто-D-Pad (HUD Vision)" else "👁️ Авто-D-Pad в Tomb Raider (HUD Vision)",
                    isDanger = gameState.hudVisionActive,
                    onClick = {
                        if (gameState.hudVisionActive) {
                            DsxForegroundService.stopHudVision(context)
                        } else {
                            if (!trActive) GameProfileEngine.activateGame(tr)
                            onRequestHudVision()
                        }
                    }
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Безопасно для геймпада: работает через MediaProjection (4 FPS), автоматически ловит ↑↓←→ прямо в Tomb Raider — даже без Спец. возможностей!",
                    color = Ps5TextSecondary,
                    fontSize = 10.sp
                )
                Spacer(Modifier.height(8.dp))
                Ps5SwitchRow(
                    title = "🛡️ Анти-сброс курков (Keep-Alive 900 мс)",
                    subtitle = "Удерживает курки и RGB поверх сигналов игры (не дёргает курок при нажатом R2)",
                    checked = gameState.antiOverwriteGuard,
                    onCheckedChange = { GameProfileEngine.setAntiOverwriteGuard(it) }
                )
                Spacer(Modifier.height(6.dp))
                Ps5SwitchRow(
                    title = "Кнопка Create (Share) переключает оружие",
                    subtitle = "Отключено по умолчанию, чтобы Create спокойно открывал Карту в Tomb Raider",
                    checked = gameState.createCyclesWeapon,
                    onCheckedChange = { GameProfileEngine.setCreateCyclesWeapon(it) }
                )
                Spacer(Modifier.height(6.dp))
                Ps5SwitchRow(
                    title = "🔥 Факел / Костёр (мерцание Lightbar)",
                    subtitle = "Живое оранжевое пламя на геймпаде, как на PS4/PS5",
                    checked = gameState.torchFlameEnabled,
                    onCheckedChange = {
                        if (!trActive) GameProfileEngine.activateGame(tr)
                        GameProfileEngine.toggleTorchFlame()
                    }
                )
                Spacer(Modifier.height(6.dp))
                Ps5SwitchRow(
                    title = "Динамическая HD-отдача и реакции кнопок",
                    subtitle = "R2 срыв тетивы/отдача • L1 золотой Инстинкт • △ удар ледорубом • ○ перекат",
                    checked = gameState.dynamicRecoilEnabled,
                    onCheckedChange = { GameProfileEngine.setDynamicRecoilEnabled(it) }
                )
                Spacer(Modifier.height(6.dp))
                Ps5SwitchRow(
                    title = "Авто-включение при запуске игры",
                    subtitle = "Пакет: com.feralinteractive.tombraider_android",
                    checked = gameState.autoDetectGame,
                    onCheckedChange = { GameProfileEngine.setAutoDetectGame(it) }
                )

                Spacer(Modifier.height(10.dp))

                // 1-tap Setup Buttons: Accessibility Service + Floating PS5 Game HUD Overlay
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Ps5SecondaryPillButton(
                        text = if (gameState.accessibilityEnabled) "Движок ВКЛ ✓" else "Вкл. движок (фон)",
                        selected = gameState.accessibilityEnabled,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                            Toast.makeText(context, "Включи «DSX Game Engine» в Спец. возможностях", Toast.LENGTH_LONG).show()
                        }
                    )
                    Ps5SecondaryPillButton(
                        text = if (gameState.overlayVisible) "Скрыть мини-HUD" else "Мини-HUD в игре",
                        selected = gameState.overlayVisible,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (gameState.overlayVisible) {
                                GameOverlayManager.hide()
                            } else if (GameOverlayManager.canDrawOverlay(context)) {
                                GameOverlayManager.show(context)
                            } else {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                                Toast.makeText(context, "Разреши «Поверх других окон» для PS5 мини-HUD", Toast.LENGTH_LONG).show()
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            return@Column
        }

        // PS5 Horizontal Category Pills + Pure-White "+ Свой" button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ProfileCategory.entries.forEach { cat ->
                    Ps5PillChip(
                        text = cat.titleRu,
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat }
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .clickable(onClick = onOpenSaveDialog)
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = Ps5TextOnWhite, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(3.dp))
                Text("Свой", color = Ps5TextOnWhite, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (filtered.isEmpty()) {
            Ps5GlassCard {
                Text(
                    "Здесь пока нет сохранённых профилей. Настрой курки и подсветку и нажми «+ Свой».",
                    color = Ps5TextSecondary,
                    fontSize = 13.sp
                )
            }
        } else {
            filtered.forEach { profile ->
                Ps5ProfileTile(
                    profile = profile,
                    isActive = profile.id == activeProfileId,
                    onApply = {
                        DsxRuntime.applyProfile(context, profile)
                        Toast.makeText(context, "Профиль PS5: ${profile.name}", Toast.LENGTH_SHORT).show()
                    },
                    onDelete = if (!profile.isBuiltIn) {
                        { DsxRuntime.deleteCustomProfile(profile.id) }
                    } else null
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun Ps5ProfileTile(
    profile: DsxProfile,
    isActive: Boolean,
    onApply: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val accent = Color(profile.accentHex)
    val shape = RoundedCornerShape(20.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    if (isActive) listOf(Ps5Blue.copy(alpha = 0.32f), Color(0xCC141C30))
                    else listOf(Color(0xB8141C2E), Color(0xA60E1525))
                )
            )
            .border(
                width = if (isActive) 1.8.dp else 1.dp,
                color = if (isActive) Ps5FocusWhite else Color.White.copy(alpha = 0.12f),
                shape = shape
            )
            .clickable(onClick = onApply)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        // Luminous vertical PlayStation lightbar indicator
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(44.dp)
                .clip(RoundedCornerShape(50))
                .background(accent)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = profile.name,
                    color = Ps5TextPrimary,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isActive) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = profile.subtitle,
                color = Ps5TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Ps5MiniTag("L2 · ${profile.leftTrigger.mode.titleRu}")
                Ps5MiniTag("R2 · ${profile.rightTrigger.mode.titleRu}")
                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(Color(profile.lightbarRed, profile.lightbarGreen, profile.lightbarBlue))
                        .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                )
            }
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Удалить", tint = Ps5Error, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TriggersTab(
    settings: DsxSettings,
    shizukuStatus: ShizukuBridgeStatus,
    liveL2: Float,
    liveR2: Float,
    onOpenSaveDialog: () -> Unit
) {
    var editingRight by remember { mutableStateOf(true) }
    val currentConfig = if (editingRight) settings.rightTrigger else settings.leftTrigger
    val currentLive = if (editingRight) liveR2 else liveL2
    val accent = if (editingRight) Ps5BlueBright else Ps5GlowCyan

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // PS5 Pure-White Active Segmented L2/R2 Switcher
        Ps5SegmentRow(
            leftTitle = "Левый L2",
            leftSub = settings.leftTrigger.mode.titleRu,
            rightTitle = "Правый R2",
            rightSub = settings.rightTrigger.mode.titleRu,
            rightSelected = editingRight,
            onSelectLeft = { editingRight = false },
            onSelectRight = { editingRight = true }
        )

        // Force Curve Card
        Ps5GlassCard {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (editingRight) "Адаптивный триггер R2" else "Адаптивный триггер L2",
                    color = Ps5TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Text(
                    text = "${(currentLive * 100).roundToInt()}%",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Spacer(Modifier.height(6.dp))
            TriggerForceCurveGraph(config = currentConfig, liveValue = currentLive, accentColor = accent)
        }

        // Trigger Mode & Parameters
        Ps5GlassCard {
            Text("Эффект сопротивления", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TriggerMode.entries.forEach { mode ->
                    Ps5PillChip(
                        text = mode.titleRu,
                        selected = currentConfig.mode == mode,
                        onClick = {
                            val updated = currentConfig.copy(mode = mode)
                            DsxRuntime.updateSettings {
                                if (editingRight) it.copy(rightTrigger = updated) else it.copy(leftTrigger = updated)
                            }
                        }
                    )
                }
            }

            Text(
                text = currentConfig.mode.descriptionRu,
                color = Ps5TextSecondary,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 6.dp)
            )

            if (currentConfig.mode != TriggerMode.OFF) {
                Spacer(Modifier.height(10.dp))
                Ps5Slider(
                    label = "Точка старта",
                    value = currentConfig.startPosition.toFloat(),
                    range = 0f..238f,
                    display = "${currentConfig.startPosition}",
                    onValueChange = { v ->
                        val updated = currentConfig.copy(startPosition = v.roundToInt())
                        DsxRuntime.updateSettings {
                            if (editingRight) it.copy(rightTrigger = updated) else it.copy(leftTrigger = updated)
                        }
                    }
                )
                if (currentConfig.mode == TriggerMode.WEAPON || currentConfig.mode == TriggerMode.SDK_WEAPON) {
                    Ps5Slider(
                        label = "Точка срыва (конец)",
                        value = currentConfig.endPosition.toFloat(),
                        range = 32f..255f,
                        display = "${currentConfig.endPosition}",
                        onValueChange = { v ->
                            val updated = currentConfig.copy(endPosition = v.roundToInt())
                            DsxRuntime.updateSettings {
                                if (editingRight) it.copy(rightTrigger = updated) else it.copy(leftTrigger = updated)
                            }
                        }
                    )
                }
                Ps5Slider(
                    label = "Жёсткость",
                    value = currentConfig.force.toFloat(),
                    range = 0f..255f,
                    display = "${((currentConfig.force / 255f) * 100).roundToInt()}%",
                    onValueChange = { v ->
                        val updated = currentConfig.copy(force = v.roundToInt())
                        DsxRuntime.updateSettings {
                            if (editingRight) it.copy(rightTrigger = updated) else it.copy(leftTrigger = updated)
                        }
                    }
                )
                if (currentConfig.mode == TriggerMode.VIBRATION || currentConfig.mode == TriggerMode.SDK_VIBRATION) {
                    Ps5Slider(
                        label = "Частота вибрации",
                        value = currentConfig.frequency.toFloat(),
                        range = 5f..60f,
                        display = "${currentConfig.frequency} Гц",
                        onValueChange = { v ->
                            val updated = currentConfig.copy(frequency = v.roundToInt())
                            DsxRuntime.updateSettings {
                                if (editingRight) it.copy(rightTrigger = updated) else it.copy(leftTrigger = updated)
                            }
                        }
                    )
                }
            }
        }

        // Apply CTA & Transport
        Ps5GlassCard {
            Ps5SwitchRow(
                title = "🛡️ Удерживать курки и RGB в фоне",
                subtitle = "Бережно поддерживает пакет 0x31 каждые 1.2 сек (авто-пауза при звуке/вибро)",
                checked = settings.backgroundKeepAliveEnabled,
                onCheckedChange = { v -> DsxRuntime.updateSettings { it.copy(backgroundKeepAliveEnabled = v) } }
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Ps5PrimaryPillButton(
                    text = "Применить курки",
                    modifier = Modifier.weight(1f),
                    onClick = { DsxRuntime.applyTriggersNow() }
                )
                Ps5SecondaryPillButton(
                    text = "Сохранить",
                    icon = Icons.Default.Add,
                    onClick = onOpenSaveDialog
                )
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HidTransportMode.entries.forEach { mode ->
                    Ps5PillChip(
                        text = mode.titleRu,
                        selected = settings.transportMode == mode,
                        onClick = { DsxRuntime.updateSettings { it.copy(transportMode = mode) } }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = shizukuStatus.lastResult,
                color = when {
                    shizukuStatus.lastResult.startsWith("OK") -> Ps5Success
                    shizukuStatus.lastResult.startsWith("ОШИБКА") -> Ps5Error
                    else -> Ps5TextSecondary
                },
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LightbarAndAudioTab(
    context: Context,
    settings: DsxSettings,
    deviceInfo: DualSenseDeviceInfo,
    gamepadInput: GamepadInputState,
    onRequestAudioHaptics: () -> Unit,
    onPickAudioFile: () -> Unit
) {
    var showAudioSection by remember { mutableStateOf(true) }
    val audioStatus by DsxRuntime.audioManager.status.collectAsState()
    val btSpeakerTest by BluetoothSpeaker0x36Engine.activeTest.collectAsState()
    val hubState by BluetoothAudioHub.state.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Ps5SegmentRow(
            leftTitle = "Подсветка RGB",
            leftSub = settings.lightbarAnimation.titleRu,
            rightTitle = "Динамик и Мик",
            rightSub = if (settings.btSpeakerUseHeadsetJack) "3.5мм (0x16)" else "Динамик (0x13)",
            rightSelected = showAudioSection,
            onSelectLeft = { showAudioSection = false },
            onSelectRight = {
                showAudioSection = true
                DsxRuntime.audioManager.scanUsbAudioDevices()
            }
        )

        Ps5GlassCard(paddingDp = 10) {
            DualSenseVisualizer(
                lightbarColor = Color(settings.lightbarRed, settings.lightbarGreen, settings.lightbarBlue),
                animationMode = settings.lightbarAnimation,
                playerLedsMask = settings.playerLeds,
                muteLedMode = settings.muteLedMode,
                leftTrigger = settings.leftTrigger,
                rightTrigger = settings.rightTrigger,
                input = gamepadInput,
                isConnected = deviceInfo.isConnected,
                showFullTesterHud = false
            )
        }

        if (showAudioSection) {
            // 1. PS5 Bluetooth Audio Output Card (Speaker 0x13 / 3.5mm Jack 0x16)
            Ps5GlassCard(focused = settings.btSpeakerStreamEnabled && settings.audioHapticsEnabled) {
                Text("Аудиовыход DualSense (Bluetooth 0x36)", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))

                Ps5SegmentRow(
                    leftTitle = "Динамик (0x13)",
                    leftSub = "Встроенный",
                    rightTitle = "Наушники 3.5 мм",
                    rightSub = "Разъём в DualSense",
                    rightSelected = settings.btSpeakerUseHeadsetJack,
                    onSelectLeft = {
                        DsxRuntime.updateSettings {
                            it.copy(btSpeakerUseHeadsetJack = false, audioOutputRoute = AudioOutputRoute.SPEAKER)
                        }
                        BluetoothSpeaker0x36Engine.sendSpeakerSetup0x31()
                    },
                    onSelectRight = {
                        DsxRuntime.updateSettings {
                            it.copy(btSpeakerUseHeadsetJack = true, audioOutputRoute = AudioOutputRoute.HEADPHONES)
                        }
                        BluetoothSpeaker0x36Engine.sendSpeakerSetup0x31()
                    }
                )

                Spacer(Modifier.height(10.dp))

                val liveOn = settings.btSpeakerStreamEnabled && settings.audioHapticsEnabled
                Ps5PrimaryPillButton(
                    text = if (liveOn) "Остановить трансляцию" else "Звук телефона → DualSense по BT",
                    icon = if (settings.btSpeakerUseHeadsetJack) Icons.Default.Headphones else Icons.AutoMirrored.Filled.VolumeUp,
                    isDanger = liveOn,
                    onClick = {
                        if (liveOn) {
                            DsxRuntime.updateSettings { it.copy(btSpeakerStreamEnabled = false) }
                            DsxForegroundService.stopAudioHaptics(context)
                        } else {
                            BluetoothAudioHub.stopAll()
                            DsxRuntime.updateSettings { it.copy(btSpeakerStreamEnabled = true) }
                            onRequestAudioHaptics()
                        }
                    }
                )

                Spacer(Modifier.height(8.dp))
                Ps5SwitchRow(
                    title = "Синхронное 3 кГц HD-вибро со звуком",
                    subtitle = "Ощущай бас и удары руками в такт звуку",
                    checked = settings.btSpeakerWithHaptics,
                    onCheckedChange = { v -> DsxRuntime.updateSettings { it.copy(btSpeakerWithHaptics = v) } }
                )

                Ps5Slider(
                    label = "Усиление звука потока",
                    value = settings.btSpeakerSoftwareGain,
                    range = 0.3f..2.5f,
                    display = "${(settings.btSpeakerSoftwareGain * 100).roundToInt()}%",
                    onValueChange = { v -> DsxRuntime.updateSettings { it.copy(btSpeakerSoftwareGain = v) } }
                )
                Ps5Slider(
                    label = "Аппаратный Preamp",
                    value = settings.speakerPreampGain.toFloat(),
                    range = 0f..7f,
                    display = "${settings.speakerPreampGain}",
                    onValueChange = { v -> DsxRuntime.updateSettings { it.copy(speakerPreampGain = v.roundToInt()) } }
                )
            }

            // 2. BT MP3 Player & Live Intercom
            Ps5GlassCard {
                Text("Плеер и Рация по Bluetooth", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Ps5SecondaryPillButton(
                        text = if (hubState.filePlaying) "Стоп трек" else "MP3 на динамик",
                        icon = if (hubState.filePlaying) Icons.Default.Stop else Icons.Default.MusicNote,
                        selected = hubState.filePlaying,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (hubState.filePlaying) BluetoothAudioHub.stopAll()
                            else onPickAudioFile()
                        }
                    )
                    Ps5SecondaryPillButton(
                        text = if (hubState.intercomActive) "Стоп рация" else "Рация (BT)",
                        icon = if (hubState.intercomActive) Icons.Default.Stop else Icons.Default.RecordVoiceOver,
                        selected = hubState.intercomActive,
                        modifier = Modifier.weight(1f),
                        onClick = { BluetoothAudioHub.toggleIntercom() }
                    )
                }

                if (hubState.filePlaying && hubState.fileName != null) {
                    Spacer(Modifier.height(8.dp))
                    Text("Играет: ${hubState.fileName}", color = Ps5GlowCyan, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Ps5VuBar("Трек", hubState.fileLevel)
                }

                if (hubState.intercomActive) {
                    Spacer(Modifier.height(8.dp))
                    Text("Говори в телефон — голос идёт на DualSense по Bluetooth", color = Ps5Success, fontSize = 11.sp)
                    Spacer(Modifier.height(4.dp))
                    Ps5VuBar("Голос", hubState.intercomLevel)
                }
            }

            // 3. PS5 Soundboard
            Ps5GlassCard {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Звуковая панель PS5", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    if (hubState.activeSoundEffect != null || btSpeakerTest != null) {
                        TextButton(onClick = { BluetoothAudioHub.stopAll() }) {
                            Text("Стоп", color = Ps5Error, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BtSoundEffect.entries.chunked(2).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            rowItems.forEach { fx ->
                                val playing = hubState.activeSoundEffect == fx
                                Ps5ActionTile(
                                    title = fx.titleRu,
                                    subtitle = fx.descRu,
                                    active = playing,
                                    modifier = Modifier.weight(1f),
                                    onClick = { BluetoothAudioHub.playSoundEffect(fx) }
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    BtSpeakerTestMode.entries.forEach { mode ->
                        val playing = btSpeakerTest == mode
                        Ps5SecondaryPillButton(
                            text = if (playing) "Стоп" else mode.titleRu,
                            selected = playing,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (playing) BluetoothSpeaker0x36Engine.stopTest()
                                else BluetoothSpeaker0x36Engine.playBluetoothSpeakerTest(mode)
                            }
                        )
                    }
                }
            }

            // 4. DualSense Mic & Mute LED (BT 0x31)
            Ps5GlassCard {
                Text("Микрофон DualSense и диод Mute", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                Text("Оранжевый диод Mute", color = Ps5TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MuteLedMode.entries.forEach { mode ->
                        Ps5PillChip(
                            text = mode.titleRu,
                            selected = settings.muteLedMode == mode,
                            onClick = {
                                DsxRuntime.updateSettings { it.copy(muteLedMode = mode) }
                                DsxRuntime.applyAudioControlsNow()
                            }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text("Источник микрофона", color = Ps5TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MicInputSource.entries.forEach { src ->
                        Ps5PillChip(
                            text = src.titleRu,
                            selected = settings.micInputSource == src,
                            onClick = {
                                DsxRuntime.updateSettings { it.copy(micInputSource = src) }
                                DsxRuntime.applyAudioControlsNow()
                            }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Ps5Slider("Громкость динамика (0x31)", settings.speakerVolume.toFloat(), 0f..255f, "${((settings.speakerVolume / 255f) * 100).roundToInt()}%") { v ->
                    DsxRuntime.updateSettings { it.copy(speakerVolume = v.roundToInt()) }
                }
                Ps5Slider("Громкость 3.5 мм (0x31)", settings.headphoneVolume.toFloat(), 0f..127f, "${((settings.headphoneVolume / 127f) * 100).roundToInt()}%") { v ->
                    DsxRuntime.updateSettings { it.copy(headphoneVolume = v.roundToInt()) }
                }
                Ps5Slider("Усиление микрофона", settings.micVolume.toFloat(), 0f..64f, "${((settings.micVolume / 64f) * 100).roundToInt()}%") { v ->
                    DsxRuntime.updateSettings { it.copy(micVolume = v.roundToInt()) }
                }

                Ps5SwitchRow(
                    title = "Аппаратный Mute микрофона",
                    subtitle = "Синхронизирован с оранжевым диодом Mute",
                    checked = settings.micMuted,
                    onCheckedChange = { m ->
                        DsxRuntime.updateSettings {
                            it.copy(micMuted = m, muteLedMode = if (m) MuteLedMode.SOLID else MuteLedMode.OFF)
                        }
                        DsxRuntime.applyAudioControlsNow()
                    }
                )

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Ps5PrimaryPillButton(
                        text = "Применить 0x31",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val res = DsxRuntime.applyAudioControlsNow()
                            Toast.makeText(context, if (res.isSuccess) "Аудио 0x31 применено" else "Ошибка", Toast.LENGTH_SHORT).show()
                        }
                    )
                    Ps5SecondaryPillButton(
                        text = "Тест BT-мик",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val dev = deviceInfo.bluetoothDevice
                            if (dev == null) Toast.makeText(context, "DualSense BT не найден", Toast.LENGTH_SHORT).show()
                            else {
                                val res = DsxRuntime.shizukuBridge.probeBluetoothInputReport(dev)
                                Toast.makeText(context, res.getOrElse { it.message ?: "Заблокировано" }, Toast.LENGTH_LONG).show()
                            }
                        }
                    )
                }
            }

            // 5. USB Audio Controls
            Ps5GlassCard {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("USB Динамик и Микрофон", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    IconButton(onClick = { DsxRuntime.audioManager.scanUsbAudioDevices() }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
                InfoRow("USB HID", if (audioStatus.usbDualSenseDetected) "Обнаружен" else "Не подключён")
                InfoRow("USB Динамик", audioStatus.usbSpeakerName)
                InfoRow("USB Микрофон", audioStatus.usbMicName)
                Spacer(Modifier.height(8.dp))
                Ps5SecondaryPillButton(
                    text = "Разблокировать USB-динамик (0x02)",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val res = DsxRuntime.audioManager.usbHelper.sendUsbSpeakerUnmute(
                            speakerVolume = settings.speakerVolume.coerceIn(0x40, 0xFF),
                            headphoneVolume = settings.headphoneVolume,
                            micVolume = settings.micVolume,
                            micMuted = settings.micMuted,
                            route = settings.audioOutputRoute
                        )
                        Toast.makeText(context, res.getOrElse { it.message ?: "Ошибка USB" }, Toast.LENGTH_SHORT).show()
                        DsxRuntime.audioManager.scanUsbAudioDevices()
                    }
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Ps5SecondaryPillButton(
                        text = "Тест USB-дин.",
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!DsxRuntime.audioManager.playSpeakerTestChime(forceUsbOnly = true)) {
                                Toast.makeText(context, "USB-динамик не найден", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    Ps5SecondaryPillButton(
                        text = if (audioStatus.micMonitoring) "Стоп мик" else "Тест USB-мик",
                        icon = Icons.Default.Mic,
                        selected = audioStatus.micMonitoring,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!DsxRuntime.audioManager.toggleMicMonitor() && !audioStatus.usbMicFound) {
                                Toast.makeText(context, "USB-микрофон не найден", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
                if (audioStatus.micMonitoring) {
                    Spacer(Modifier.height(8.dp))
                    Ps5VuBar("USB Мик", audioStatus.micLevel)
                }
            }
            return@Column
        }

        // RGB Lightbar Section
        Ps5GlassCard {
            Text("Световая панель Lightbar", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))

            val swatches = listOf(
                Triple(0, 112, 209),
                Triple(86, 204, 242),
                Triple(46, 229, 157),
                Triple(180, 255, 0),
                Triple(255, 214, 0),
                Triple(255, 130, 0),
                Triple(255, 45, 85),
                Triple(255, 0, 170),
                Triple(140, 82, 255),
                Triple(255, 255, 255),
                Triple(90, 130, 255),
                Triple(0, 0, 0)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                swatches.forEach { (r, g, b) ->
                    val c = Color(r, g, b)
                    val sel = settings.lightbarRed == r && settings.lightbarGreen == g && settings.lightbarBlue == b
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(
                                width = if (sel) 2.6.dp else 1.dp,
                                color = if (sel) Color.White else Color.White.copy(alpha = 0.25f),
                                shape = CircleShape
                            )
                            .clickable {
                                DsxRuntime.updateSettings {
                                    it.copy(lightbarRed = r, lightbarGreen = g, lightbarBlue = b, lightbarAnimation = LightbarAnimationMode.STATIC)
                                }
                                DsxRuntime.applyLightbarColor(r, g, b)
                            }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Ps5Slider("Red", settings.lightbarRed.toFloat(), 0f..255f, "${settings.lightbarRed}", Color(0xFFFF5A6E)) { v ->
                val r = v.roundToInt()
                DsxRuntime.updateSettings { it.copy(lightbarRed = r) }
                DsxRuntime.applyLightbarColor(r, settings.lightbarGreen, settings.lightbarBlue)
            }
            Ps5Slider("Green", settings.lightbarGreen.toFloat(), 0f..255f, "${settings.lightbarGreen}", Ps5Success) { v ->
                val g = v.roundToInt()
                DsxRuntime.updateSettings { it.copy(lightbarGreen = g) }
                DsxRuntime.applyLightbarColor(settings.lightbarRed, g, settings.lightbarBlue)
            }
            Ps5Slider("Blue", settings.lightbarBlue.toFloat(), 0f..255f, "${settings.lightbarBlue}", Ps5BlueBright) { v ->
                val b = v.roundToInt()
                DsxRuntime.updateSettings { it.copy(lightbarBlue = b) }
                DsxRuntime.applyLightbarColor(settings.lightbarRed, settings.lightbarGreen, b)
            }
        }

        // Player LEDs
        Ps5GlassCard {
            Text("Индикатор игрока (Player LEDs)", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                for (i in 0 until 5) {
                    val on = (settings.playerLeds and (1 shl i)) != 0
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(if (on) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                            .border(
                                width = if (on) 1.8.dp else 1.dp,
                                color = if (on) Color.White else Ps5GlassBorder,
                                shape = CircleShape
                            )
                            .clickable {
                                val updatedMask = settings.playerLeds xor (1 shl i)
                                DsxRuntime.updateSettings { it.copy(playerLeds = updatedMask) }
                                DsxRuntime.applyLightbarColor(settings.lightbarRed, settings.lightbarGreen, settings.lightbarBlue)
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (on) 11.dp else 6.dp)
                                .clip(CircleShape)
                                .background(if (on) Color.White else Ps5TextSecondary.copy(alpha = 0.35f))
                        )
                    }
                }
            }
        }

        // Animations
        Ps5GlassCard {
            Text("Фоновая анимация", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LightbarAnimationMode.entries.forEach { mode ->
                    Ps5PillChip(
                        text = mode.titleRu,
                        selected = settings.lightbarAnimation == mode,
                        onClick = {
                            DsxRuntime.updateSettings { it.copy(lightbarAnimation = mode) }
                            if (mode != LightbarAnimationMode.STATIC) {
                                DsxForegroundService.ensureRunning(context)
                            }
                        }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Ps5SwitchRow(
                title = "Отправлять RGB через пакет 0x31",
                subtitle = if (deviceInfo.hasRgbLight) "Синхронизирует и Lightbar, и Player LEDs" else "Обязательно для устройств без LightsManager",
                checked = settings.sendRgbViaShizukuAlso,
                onCheckedChange = { c -> DsxRuntime.updateSettings { it.copy(sendRgbViaShizukuAlso = c) } }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HapticsTab(
    context: Context,
    settings: DsxSettings,
    audioLevel: Pair<Float, Float>,
    onRequestAudioHaptics: () -> Unit
) {
    val playingPattern by HdHapticsEngine.playingPattern.collectAsState()
    val playingWave by WaveHaptics0x32Engine.playingDemo.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Engine selector
        Ps5GlassCard {
            Text("Тактильная отдача (Haptic Feedback)", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HapticDriverMode.entries.forEach { mode ->
                    Ps5PillChip(
                        text = mode.titleRu,
                        selected = settings.hapticDriverMode == mode,
                        onClick = { DsxRuntime.updateSettings { it.copy(hapticDriverMode = mode) } }
                    )
                }
            }
            Text(settings.hapticDriverMode.descRu, color = Ps5TextSecondary, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(6.dp))
            Ps5Slider(
                label = "Интенсивность актуаторов",
                value = settings.hdMasterStrength,
                range = 0.2f..1.0f,
                display = "${(settings.hdMasterStrength * 100).roundToInt()}%",
                onValueChange = { v -> DsxRuntime.updateSettings { it.copy(hdMasterStrength = v) } }
            )
        }

        // Audio-to-Haptics
        Ps5GlassCard(focused = settings.audioHapticsEnabled) {
            Text("HD Audio-to-Haptics (Звук игры → Вибро)", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AudioHapticPreset.entries.forEach { preset ->
                    Ps5PillChip(
                        text = preset.titleRu,
                        selected = settings.audioHapticPreset == preset,
                        onClick = { DsxRuntime.updateSettings { it.copy(audioHapticPreset = preset) } }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Ps5PrimaryPillButton(
                text = if (settings.audioHapticsEnabled) "Остановить HD Audio-Haptics" else "Запустить HD Audio-Haptics",
                icon = Icons.Default.GraphicEq,
                isDanger = settings.audioHapticsEnabled,
                onClick = {
                    if (settings.audioHapticsEnabled) DsxForegroundService.stopAudioHaptics(context)
                    else onRequestAudioHaptics()
                }
            )

            Spacer(Modifier.height(10.dp))
            Ps5VuBar("Бас (L)", audioLevel.first)
            Spacer(Modifier.height(6.dp))
            Ps5VuBar("Пики (R)", audioLevel.second)

            Spacer(Modifier.height(8.dp))
            Ps5Slider("Чувствительность DSP", settings.audioSensitivity, 0.5f..3.5f, "${"%.1f".format(settings.audioSensitivity)}x") { v ->
                DsxRuntime.updateSettings { it.copy(audioSensitivity = v) }
            }
            Ps5Slider("Порог шума", settings.audioThreshold, 0f..0.35f, "${(settings.audioThreshold * 100).roundToInt()}%") { v ->
                DsxRuntime.updateSettings { it.copy(audioThreshold = v) }
            }
        }

        // 3 kHz Wave 0x32 Demos
        Ps5GlassCard {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("PS5 3 кГц Волна (Report 0x32)", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                if (playingWave != null) {
                    TextButton(onClick = { WaveHaptics0x32Engine.stopDemo() }) {
                        Text("Стоп", color = Ps5Error, fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Wave0x32Demo.entries.chunked(2).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        rowItems.forEach { demo ->
                            Ps5ActionTile(
                                title = demo.titleRu,
                                subtitle = demo.descRu,
                                active = playingWave == demo,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (playingWave == demo) WaveHaptics0x32Engine.stopDemo()
                                    else WaveHaptics0x32Engine.playDemo(demo)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 8 HD Patterns Lab
        Ps5GlassCard {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Эффекты HD-актуаторов", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                if (playingPattern != null) {
                    TextButton(onClick = { HdHapticsEngine.stopPattern() }) {
                        Text("Стоп", color = Ps5Error, fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HdHapticPattern.entries.chunked(2).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        rowItems.forEach { pattern ->
                            Ps5ActionTile(
                                title = pattern.titleRu,
                                subtitle = pattern.descRu,
                                active = playingPattern == pattern,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (playingPattern == pattern) HdHapticsEngine.stopPattern()
                                    else HdHapticsEngine.playPattern(pattern)
                                }
                            )
                        }
                    }
                }
            }
        }

        // Manual pulse
        Ps5GlassCard {
            Text("Ручной тест актуаторов", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Ps5SecondaryPillButton("Лев", Icons.Default.Vibration, modifier = Modifier.weight(1f)) {
                    DsxRuntime.sendHdRumbleFrame(220, 0)
                }
                Ps5SecondaryPillButton("Прав", modifier = Modifier.weight(1f)) {
                    DsxRuntime.sendHdRumbleFrame(0, 220)
                }
                Ps5SecondaryPillButton("Оба", modifier = Modifier.weight(1f)) {
                    DsxRuntime.sendHdRumbleFrame(255, 255)
                }
                Ps5SecondaryPillButton("Стоп", modifier = Modifier.weight(1f)) {
                    HdHapticsEngine.stopPattern()
                    DsxRuntime.sendHdRumbleFrame(0, 0)
                }
            }
        }
    }
}

@Composable
private fun DiagnosticsTab(
    context: Context,
    deviceInfo: DualSenseDeviceInfo,
    shizukuStatus: ShizukuBridgeStatus,
    settings: DsxSettings,
    gamepadInput: GamepadInputState,
    onLaunchAstroDemo: () -> Unit = {},
    onRestartSetupWizard: () -> Unit = {}
) {
    val gameState by GameProfileEngine.state.collectAsState()
    val powerManager = remember(context) { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    val batteryIgnored = powerManager.isIgnoringBatteryOptimizations(context.packageName)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Replay Astro's Playroom Controller Demo or First-Run Setup Wizard anytime!
        Ps5GlassCard(focused = true, paddingDp = 12) {
            Text("Интерактивное демо DualSense", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                "Повтори полную презентацию DualSense в стиле Astro's Playroom (кнопки, курки, гироскоп-боты, ветряк-микрофон, HD-поверхности и запуск Astro!)",
                color = Ps5TextSecondary,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Ps5PrimaryPillButton(
                    text = "🎮 Astro Demo",
                    modifier = Modifier.weight(1f),
                    onClick = onLaunchAstroDemo
                )
                Ps5SecondaryPillButton(
                    text = "Мастер настройки",
                    modifier = Modifier.weight(1f),
                    onClick = onRestartSetupWizard
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Ps5GlassCard(modifier = Modifier.weight(1f), paddingDp = 12) {
                Text("Батарея", color = Ps5TextSecondary, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                Text(deviceInfo.batteryPercent?.let { "$it%" } ?: "—", color = Color.White, fontWeight = FontWeight.Light, fontSize = 26.sp)
                Text(deviceInfo.batteryStatus, color = Ps5GlowCyan, fontSize = 11.sp)
            }
            Ps5GlassCard(modifier = Modifier.weight(1f), paddingDp = 12) {
                Text("BT HID", color = Ps5TextSecondary, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                Text(if (shizukuStatus.hidHostBound) "Активен" else "Ожидание", color = if (shizukuStatus.hidHostBound) Ps5Success else Ps5Amber, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                Text("TX ✓${shizukuStatus.txOkCount} / ✗${shizukuStatus.txFailCount}", color = if (shizukuStatus.txFailCount > 0) Ps5Error else Ps5GlowCyan, fontSize = 11.sp)
            }
        }

        Ps5GlassCard {
            Text("Статус фоновой службы (OriginOS / Android)", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            InfoRow("Foreground Service", settings.fgsStatusText)
            InfoRow("Исключение батареи", if (batteryIgnored) "Разрешено ✓" else "Ограничено ✗")
            InfoRow("Движок игр (Accessibility)", if (gameState.accessibilityEnabled) "Активен ✓" else "Выключен ✗")
            InfoRow("Последний BT пакет", when (shizukuStatus.lastTxOk) {
                true -> "Доставлен ✓"
                false -> "ОШИБКА ✗"
                null -> "Не отправлялся"
            })
            if (!shizukuStatus.lastTxError.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(shizukuStatus.lastTxError, color = Ps5Error, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }

        Ps5GlassCard {
            Text("Сведения о контроллере", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            InfoRow("Устройство", deviceInfo.name)
            InfoRow("VID / PID", "0x${deviceInfo.vendorId.toString(16).uppercase()} / 0x${deviceInfo.productId.toString(16).uppercase()}")
            InfoRow("BT MAC", deviceInfo.bluetoothAddress)
            InfoRow("Гироскоп", if (deviceInfo.hasGyro) "X=${"%.2f".format(deviceInfo.gyroX)} Y=${"%.2f".format(deviceInfo.gyroY)} Z=${"%.2f".format(deviceInfo.gyroZ)}" else "Нет")
            InfoRow("L2 / R2", "${(gamepadInput.l2 * 100).roundToInt()}% / ${(gamepadInput.r2 * 100).roundToInt()}%")
            InfoRow("Стики", "(${"%.2f".format(gamepadInput.leftStickX)}, ${"%.2f".format(gamepadInput.leftStickY)}) • (${"%.2f".format(gamepadInput.rightStickX)}, ${"%.2f".format(gamepadInput.rightStickY)})")
        }

        Ps5GlassCard {
            Text("Системные методы IBluetoothHidHost", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            if (shizukuStatus.hidHostMethods.isEmpty()) {
                Text("Методы не обнаружены", color = Ps5TextSecondary, fontSize = 12.sp)
            } else {
                shizukuStatus.hidHostMethods.forEach { sig ->
                    Text(sig, color = Ps5GlowCyan, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        Ps5GlassCard {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Системный журнал", color = Ps5TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Row {
                    IconButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("DSX Logs", shizukuStatus.logs.joinToString("\n")))
                        Toast.makeText(context, "Лог скопирован", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Копировать", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { DsxRuntime.shizukuBridge.clearLogs() }) {
                        Icon(Icons.Default.Delete, contentDescription = "Очистить", tint = Ps5Error, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xB3050812))
                    .border(1.dp, Ps5GlassBorder, RoundedCornerShape(14.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = if (shizukuStatus.logs.isEmpty()) "Журнал пуст..." else shizukuStatus.logs.joinToString("\n"),
                    color = Color(0xFFC5D2EA),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

@Composable
private fun SaveProfileDialog(
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var subtitle by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Ps5GlassElevated,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Сохранить профиль PS5", color = Color.White, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Текущие настройки адаптивных курков, RGB-подсветки, Player LEDs и Audio-to-Haptics будут сохранены.",
                    color = Ps5TextSecondary,
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название (напр. COD Mobile)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text("Описание (необязательно)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, subtitle) },
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ps5TextOnWhite),
                shape = RoundedCornerShape(50)
            ) {
                Text("Сохранить", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", color = Ps5TextSecondary)
            }
        }
    )
}

@Composable
private fun Ps5SegmentRow(
    leftTitle: String,
    leftSub: String,
    rightTitle: String,
    rightSub: String,
    rightSelected: Boolean,
    onSelectLeft: () -> Unit,
    onSelectRight: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, Ps5GlassBorder, RoundedCornerShape(50))
            .padding(4.dp)
    ) {
        Ps5SegmentHalf(leftTitle, leftSub, !rightSelected, Modifier.weight(1f), onSelectLeft)
        Ps5SegmentHalf(rightTitle, rightSub, rightSelected, Modifier.weight(1f), onSelectRight)
    }
}

@Composable
private fun Ps5SegmentHalf(
    title: String,
    subtitle: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 6.dp)
    ) {
        Text(
            text = title,
            color = if (selected) Ps5TextOnWhite else Color.White,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 12.sp,
            maxLines = 1
        )
        Text(
            text = subtitle,
            color = if (selected) Ps5TextOnWhite.copy(alpha = 0.7f) else Ps5TextSecondary,
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun Ps5PillChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.07f))
            .border(
                width = 1.dp,
                color = if (selected) Color.White else Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(50)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp)
    ) {
        Text(
            text = text,
            color = if (selected) Ps5TextOnWhite else Color.White,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun Ps5ActionTile(
    title: String,
    subtitle: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                if (active) Ps5Blue.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.06f)
            )
            .border(
                width = if (active) 1.6.dp else 1.dp,
                color = if (active) Color.White else Color.White.copy(alpha = 0.12f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        Text(
            text = title,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = subtitle,
            color = if (active) Color.White.copy(alpha = 0.85f) else Ps5TextSecondary,
            fontSize = 10.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 13.sp
        )
    }
}

@Composable
private fun Ps5SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Ps5TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Ps5TextSecondary, fontSize = 10.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Ps5TextOnWhite,
                checkedTrackColor = Color.White,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color.White.copy(alpha = 0.16f)
            )
        )
    }
}

@Composable
private fun Ps5MiniTag(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, color = Ps5TextSecondary, fontSize = 10.sp)
    }
}

@Composable
private fun Ps5VuBar(label: String, value: Float) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, color = Ps5TextSecondary, fontSize = 11.sp, modifier = Modifier.width(56.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(7.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.10f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(value.coerceIn(0f, 1f))
                    .height(7.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(Ps5BlueBright, Ps5GlowCyan, Color.White)))
            )
        }
    }
}

@Composable
private fun Ps5Slider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    activeColor: Color = Color.White,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(label, color = Ps5TextSecondary, fontSize = 12.sp)
            Text(display, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = activeColor,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
            )
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Text(label, color = Ps5TextSecondary, fontSize = 12.sp)
        Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}
