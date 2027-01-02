package com.dsx.android.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.dsx.android.R
import com.dsx.android.controller.AstroSoundCue
import com.dsx.android.controller.BluetoothAudioHub
import com.dsx.android.data.DsxRuntime
import com.dsx.android.protocol.DualSenseOutputState
import com.dsx.android.protocol.TriggerConfig
import com.dsx.android.protocol.TriggerMode
import com.dsx.android.service.DsxForegroundService
import com.dsx.android.ui.components.PlayStationSymbolsLogo
import com.dsx.android.ui.components.Ps5AnimatedBackdrop
import com.dsx.android.ui.components.Ps5GlassCard
import com.dsx.android.ui.components.Ps5PrimaryPillButton
import com.dsx.android.ui.theme.Ps5Amber
import com.dsx.android.ui.theme.Ps5BlueBright
import com.dsx.android.ui.theme.Ps5GlowCyan
import com.dsx.android.ui.theme.Ps5Success
import com.dsx.android.ui.theme.Ps5TextOnWhite
import com.dsx.android.ui.theme.Ps5TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.sqrt

private enum class OnboardingPhase {
    WELCOME_AGREEMENT,
    PERMISSIONS_SETUP,
    ASTRO_DEMO
}

@Composable
fun FirstRunExperienceRoot(
    startDirectlyInDemo: Boolean = false,
    onRequestRuntimePermissions: () -> Unit,
    onFinishAll: () -> Unit
) {
    var phase by remember {
        mutableStateOf(if (startDirectlyInDemo) OnboardingPhase.ASTRO_DEMO else OnboardingPhase.WELCOME_AGREEMENT)
    }

    AnimatedContent(targetState = phase, label = "onboarding_phase") { current ->
        when (current) {
            OnboardingPhase.WELCOME_AGREEMENT -> WelcomeAgreementScreen(
                onContinue = { phase = OnboardingPhase.PERMISSIONS_SETUP }
            )

            OnboardingPhase.PERMISSIONS_SETUP -> PermissionsSetupScreen(
                onRequestRuntimePermissions = onRequestRuntimePermissions,
                onStartAstroDemo = { phase = OnboardingPhase.ASTRO_DEMO },
                onSkipToApp = onFinishAll
            )

            OnboardingPhase.ASTRO_DEMO -> AstroControllerDemoScreen(
                onComplete = onFinishAll
            )
        }
    }
}

@Composable
private fun WelcomeAgreementScreen(onContinue: () -> Unit) {
    var agreed by remember { mutableStateOf(false) }

    val pulse by rememberInfiniteTransition(label = "welcome_pulse").animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "float"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Ps5AnimatedBackdrop(accentColor = Ps5BlueBright)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 28.dp)
        ) {
            Spacer(Modifier.height(10.dp))
            PlayStationSymbolsLogo()
            Spacer(Modifier.height(10.dp))
            Text(
                text = "DSX ANDROID",
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 4.sp
            )
            Text(
                text = "DualSense Wireless Controller Experience",
                color = Ps5GlowCyan,
                fontSize = 12.sp,
                letterSpacing = 1.sp
            )

            Spacer(Modifier.height(18.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .aspectRatio(1024f / 727f)
                    .graphicsLayer {
                        translationY = pulse
                        rotationX = pulse * 0.55f
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Ps5BlueBright.copy(alpha = 0.42f), Color.Transparent),
                            center = center,
                            radius = size.maxDimension * 0.55f
                        )
                    )
                }
                Image(
                    painter = painterResource(id = R.drawable.dualsense_base),
                    contentDescription = "DualSense",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(16.dp))

            Ps5GlassCard(focused = true, paddingDp = 16) {
                Text(
                    "Пользовательское соглашение и доступы",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Чтобы адаптивные курки L2/R2, HD-вибрация 3 кГц, встроенный BT-динамик, подсветка Lightbar и игровые профили работали полноценно на Android без Root, приложению потребуются системные разрешения:\n\n" +
                        "• Bluetooth (Устройства поблизости) — прямая отправка команд 0x31 / 0x32 / 0x36 на DualSense.\n" +
                        "• Микрофон — интерактивный тест ветряка в 3D Astro Demo, BT-рация и захват звука.\n" +
                        "• Уведомления и работа в фоне — защита курков и профиля после сворачивания.\n" +
                        "• Поверх окон (опционально) — плавающий мини-HUD в играх.\n\n" +
                        "Все данные обрабатываются локально на вашем устройстве. Приложение не собирает и не отправляет персональную информацию.",
                    color = Ps5TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.5.sp
                )

                Spacer(Modifier.height(12.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .clickable { agreed = !agreed }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Checkbox(
                        checked = agreed,
                        onCheckedChange = { agreed = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = Color.White,
                            checkmarkColor = Ps5TextOnWhite,
                            uncheckedColor = Ps5TextSecondary
                        )
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "Я принимаю условия и готов выдать разрешения для работы DualSense",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = if (agreed) 1f else 0.45f }
            ) {
                Ps5PrimaryPillButton(
                    text = "Принять и настроить разрешения →",
                    onClick = { if (agreed) onContinue() }
                )
            }
        }
    }
}

@Composable
private fun PermissionsSetupScreen(
    onRequestRuntimePermissions: () -> Unit,
    onStartAstroDemo: () -> Unit,
    onSkipToApp: () -> Unit
) {
    val context = LocalContext.current
    val deviceInfo by DsxRuntime.controllerManager.deviceInfo.collectAsState()
    val shizukuStatus by DsxRuntime.shizukuBridge.status.collectAsState()

    var hasBt by remember { mutableStateOf(false) }
    var hasMic by remember { mutableStateOf(false) }
    var hasNotif by remember { mutableStateOf(true) }
    var hasBattery by remember { mutableStateOf(false) }
    var hasOverlay by remember { mutableStateOf(false) }

    fun refreshAllChecks() {
        hasBt = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        hasBattery = pm.isIgnoringBatteryOptimizations(context.packageName)
        hasOverlay = Settings.canDrawOverlays(context)
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            refreshAllChecks()
            if (hasBt && !shizukuStatus.hidHostBound) {
                DsxRuntime.controllerManager.scanControllers()
                DsxRuntime.shizukuBridge.bindBluetoothHidHostProxy()
            }
            delay(700)
        }
    }

    val coreReady = hasBt

    Box(modifier = Modifier.fillMaxSize()) {
        Ps5AnimatedBackdrop(accentColor = if (coreReady && deviceInfo.isConnected) Ps5GlowCyan else Ps5BlueBright)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text("Настройка DualSense", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Light)
                    Text("Шаг 2 из 2 • Выдайте разрешения перед 3D Astro Demo", color = Ps5TextSecondary, fontSize = 11.sp)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable {
                            refreshAllChecks()
                            DsxRuntime.controllerManager.scanControllers()
                            DsxRuntime.shizukuBridge.bindBluetoothHidHostProxy()
                        }
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }

            if (!hasBt || !hasMic || !hasNotif) {
                Ps5PrimaryPillButton(
                    text = "Выдать Bluetooth, Микрофон и Уведомления",
                    onClick = {
                        onRequestRuntimePermissions()
                        refreshAllChecks()
                    }
                )
            }

            PermissionChecklistRow(
                icon = Icons.Default.Bluetooth,
                title = "Bluetooth (Устройства поблизости)",
                subtitle = "Обязательно для курков, HD-вибро и BT-динамика DualSense",
                granted = hasBt,
                required = true,
                onAction = onRequestRuntimePermissions
            )

            PermissionChecklistRow(
                icon = Icons.Default.Mic,
                title = "Микрофон (Запись аудио)",
                subtitle = "Для 3D-ветряка в Astro Demo и рации DualSense",
                granted = hasMic,
                required = false,
                onAction = onRequestRuntimePermissions
            )

            PermissionChecklistRow(
                icon = Icons.Default.Notifications,
                title = "Уведомления (Фоновая служба)",
                subtitle = "Позволяет удерживать профиль активным после сворачивания",
                granted = hasNotif,
                required = false,
                onAction = onRequestRuntimePermissions
            )

            PermissionChecklistRow(
                icon = Icons.Default.BatteryChargingFull,
                title = "Работа в фоне (Без ограничений батареи)",
                subtitle = "Защищает от заморозки OriginOS / Android во время игр",
                granted = hasBattery,
                required = false,
                onAction = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }.onFailure {
                        context.startActivity(
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            )

            PermissionChecklistRow(
                icon = Icons.Default.Layers,
                title = "Поверх других окон (Мини-HUD)",
                subtitle = "Плавающая PS5-панель для смены оружия и проверки BT в игре",
                granted = hasOverlay,
                required = false,
                onAction = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            )

            Ps5GlassCard(focused = deviceInfo.isConnected, paddingDp = 12) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(
                        Icons.Default.SportsEsports,
                        contentDescription = null,
                        tint = if (deviceInfo.isConnected) Ps5GlowCyan else Ps5Amber,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (deviceInfo.isConnected) "DualSense подключён ✓" else "Подключи DualSense по Bluetooth",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            if (deviceInfo.isConnected) {
                                "${deviceInfo.name} · BT HID: ${if (shizukuStatus.hidHostBound) "Готов ✓" else "Ожидание..."} · Батарея: ${deviceInfo.batteryPercent?.let { "$it%" } ?: "—"}"
                            } else {
                                "Зажми Create + PS до мигания и подключи в настройках Bluetooth"
                            },
                            color = Ps5TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Box(modifier = Modifier.graphicsLayer { alpha = if (coreReady) 1f else 0.45f }) {
                Ps5PrimaryPillButton(
                    text = "🎮 Запустить 3D Astro's Playroom Demo →",
                    onClick = {
                        if (coreReady) {
                            DsxForegroundService.ensureRunning(context)
                            onStartAstroDemo()
                        } else {
                            onRequestRuntimePermissions()
                        }
                    }
                )
            }

            TextButton(
                onClick = {
                    if (coreReady) {
                        DsxForegroundService.ensureRunning(context)
                        onSkipToApp()
                    } else {
                        onRequestRuntimePermissions()
                    }
                },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text(
                    if (coreReady) "Пропустить демо и перейти в DSX" else "Сначала выдайте разрешение Bluetooth",
                    color = Ps5TextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun PermissionChecklistRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    required: Boolean,
    onAction: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (granted) Ps5Success.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.06f))
            .border(
                width = 1.dp,
                color = if (granted) Ps5Success.copy(alpha = 0.55f) else if (required) Ps5Amber.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.14f),
                shape = shape
            )
            .clickable(enabled = !granted, onClick = onAction)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (granted) Ps5Success else Color.White,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(subtitle, color = Ps5TextSecondary, fontSize = 10.5.sp, lineHeight = 14.sp)
        }
        Spacer(Modifier.width(8.dp))
        if (granted) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Ps5Success, modifier = Modifier.size(22.dp))
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text("Выдать", color = Ps5TextOnWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Full 60 FPS WebGL2 PBR 3D ASTRO'S PLAYROOM Controller Demo!
 * Hosts our offline Three.js PBR 3D studio (app/src/main/assets/astro_demo/index.html)
 * with a live bi-directional Kotlin <-> WebGL2 hardware bridge driving real DualSense:
 *  - Adaptive Triggers L2/R2 (0x31)
 *  - Directional Stereo HD Voice-Coil Haptics (0x31)
 *  - Built-in Bluetooth Speaker PS5 chimes & fanfare (0x36 Opus)
 *  - Synchronized RGB Lightbar & Player LEDs
 *  - Real 6-Axis DualSense Gyroscope & Microphone Blow Turbine!
 */
@SuppressLint("SetJavaScriptEnabled", "MissingPermission")
@Composable
fun AstroControllerDemoScreen(onComplete: () -> Unit) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var activeStage by remember { mutableIntStateOf(0) }
    var liveMicLevel by remember { mutableFloatStateOf(0f) }

    fun sendHardwareState(
        stageIdx: Int = activeStage,
        rumbleL: Int = 0,
        rumbleR: Int = 0,
        enableRumble: Boolean = false,
        r: Int = 0,
        g: Int = 140,
        b: Int = 255
    ) {
        val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice ?: return
        if (!DsxRuntime.shizukuBridge.status.value.hidHostBound) return
        val triggersOn = (stageIdx == 2)
        val lTrig = if (triggersOn) TriggerConfig(TriggerMode.RESISTANCE, startPosition = 18, force = 235) else TriggerConfig(TriggerMode.OFF)
        val rTrig = if (triggersOn) TriggerConfig(TriggerMode.SDK_WEAPON, startPosition = 48, endPosition = 165, force = 255) else TriggerConfig(TriggerMode.OFF)

        val pkt = DualSenseOutputState(
            leftTrigger = lTrig,
            rightTrigger = rTrig,
            enableTriggers = true,
            enableRumble = enableRumble,
            useImprovedHdRumble = true,
            rumbleLeft = rumbleL.coerceIn(0, 255),
            rumbleRight = rumbleR.coerceIn(0, 255),
            lightbarRed = r.coerceIn(0, 255),
            lightbarGreen = g.coerceIn(0, 255),
            lightbarBlue = b.coerceIn(0, 255),
            enableLightbar = true,
            playerLeds = 0x04,
            enablePlayerLeds = true
        )
        DsxRuntime.shizukuBridge.sendDualSenseReport(dev, pkt, DsxRuntime.settings.value.transportMode, silent = true)
    }

    // JS -> Kotlin Bridge
    val jsBridge = remember {
        object {
            @JavascriptInterface
            fun onStageChanged(stageIndex: Int) {
                activeStage = stageIndex
                val (r, g, b) = when (stageIndex) {
                    0 -> Triple(0, 150, 255)
                    1 -> Triple(50, 165, 255)
                    2 -> Triple(255, 130, 0)
                    3 -> Triple(0, 225, 255)
                    4 -> Triple(79, 195, 247)
                    else -> Triple(0, 112, 255)
                }
                sendHardwareState(stageIdx = stageIndex, enableRumble = true, rumbleL = 0, rumbleR = 0, r = r, g = g, b = b)
            }

            @JavascriptInterface
            fun pulseHaptic(left: Int, right: Int, durationMs: Int, r: Int, g: Int, b: Int) {
                sendHardwareState(stageIdx = activeStage, rumbleL = left, rumbleR = right, enableRumble = true, r = r, g = g, b = b)
                mainHandler.postDelayed({
                    sendHardwareState(stageIdx = activeStage, rumbleL = 0, rumbleR = 0, enableRumble = true, r = r, g = g, b = b)
                }, durationMs.coerceIn(20, 600).toLong())
            }

            @JavascriptInterface
            fun playAstroSound(cueName: String, pitch: Double) {
                val cue = runCatching { AstroSoundCue.valueOf(cueName) }.getOrDefault(AstroSoundCue.BUTTON_POP)
                BluetoothAudioHub.playAstroCue(cue, pitchShift = pitch.coerceIn(0.6, 1.8))
            }

            @JavascriptInterface
            fun onDemoFinished() {
                mainHandler.post { onComplete() }
            }
        }
    }

    // Live Microphone listener ONLY during Stage 3 (3D Wind Turbine Blow!)
    LaunchedEffect(activeStage) {
        if (activeStage != 3) {
            liveMicLevel = 0f
            return@LaunchedEffect
        }
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) return@LaunchedEffect

        withContext(Dispatchers.IO) {
            val sr = 16000
            val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(1024)
            val recorder = runCatching {
                AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sr)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .build()
            }.getOrNull() ?: return@withContext

            val buf = ShortArray(512)
            var tick = 0
            try {
                recorder.startRecording()
                while (isActive && activeStage == 3) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (read <= 0) continue
                    var sum = 0.0
                    for (i in 0 until read) {
                        val n = buf[i] / 32768.0
                        sum += n * n
                    }
                    val level = (sqrt(sum / read).toFloat() * 4.5f).coerceIn(0f, 1f)
                    liveMicLevel = level

                    tick++
                    if (tick % 2 == 0) {
                        val wind = (level - 0.14f).coerceAtLeast(0f)
                        val amp = (wind * 215f).toInt().coerceIn(0, 210)
                        sendHardwareState(stageIdx = 3, rumbleL = amp / 2, rumbleR = amp, enableRumble = true, r = (wind * 150).toInt(), g = 225, b = 255)
                    }
                }
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                liveMicLevel = 0f
                sendHardwareState(stageIdx = activeStage, rumbleL = 0, rumbleR = 0, enableRumble = true, r = 0, g = 180, b = 255)
            }
        }
    }

    // 60 FPS Kotlin -> WebGL2 input push loop!
    LaunchedEffect(webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        while (isActive) {
            val inp = DsxRuntime.gamepadInput.value
            val dev = DsxRuntime.controllerManager.deviceInfo.value
            var mask = 0
            if (inp.cross) mask = mask or (1 shl 0)
            if (inp.circle) mask = mask or (1 shl 1)
            if (inp.square) mask = mask or (1 shl 2)
            if (inp.triangle) mask = mask or (1 shl 3)
            if (inp.l1) mask = mask or (1 shl 4)
            if (inp.r1) mask = mask or (1 shl 5)
            if (inp.dpadUp) mask = mask or (1 shl 6)
            if (inp.dpadDown) mask = mask or (1 shl 7)
            if (inp.dpadLeft) mask = mask or (1 shl 8)
            if (inp.dpadRight) mask = mask or (1 shl 9)
            if (inp.touchpadClick) mask = mask or (1 shl 10)
            if (inp.l3) mask = mask or (1 shl 11)
            if (inp.r3) mask = mask or (1 shl 12)

            val js = String.format(
                Locale.US,
                "window.onDsxInput&&window.onDsxInput(%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%d,%.3f,%.3f,%.3f,%.3f);",
                inp.leftStickX, inp.leftStickY,
                inp.rightStickX, inp.rightStickY,
                inp.l2, inp.r2,
                mask,
                dev.gyroX, dev.gyroY, dev.gyroZ,
                liveMicLevel
            )
            wv.evaluateJavascript(js, null)
            delay(16)
        }
    }

    // Cleanly reset DualSense & release WebView when leaving Astro Demo
    DisposableEffect(Unit) {
        onDispose {
            BluetoothAudioHub.stopAll()
            sendHardwareState(stageIdx = 0, rumbleL = 0, rumbleR = 0, enableRumble = true, r = 0, g = 112, b = 209)
            runCatching { webViewRef?.destroy() }
            webViewRef = null
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0C53D8))) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    setBackgroundColor(0xFF0C53D8.toInt())
                    // Keep non-focusable so MainActivity ALWAYS receives 100% of DualSense inputs cleanly!
                    isFocusable = false
                    isFocusableInTouchMode = false
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        allowFileAccess = true
                        allowFileAccessFromFileURLs = true
                        allowUniversalAccessFromFileURLs = true
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        useWideViewPort = true
                        loadWithOverviewMode = true
                    }
                    addJavascriptInterface(jsBridge, "DsxAstroBridge")
                    loadUrl("file:///android_asset/astro_demo/index.html")
                    webViewRef = this
                }
            }
        )
    }
}
