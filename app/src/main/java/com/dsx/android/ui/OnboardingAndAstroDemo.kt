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
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.material.icons.filled.Air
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.dsx.android.R
import com.dsx.android.controller.AstroSoundCue
import com.dsx.android.controller.BluetoothAudioHub
import com.dsx.android.controller.DualSenseDeviceInfo
import com.dsx.android.controller.GamepadInputState
import com.dsx.android.data.DsxRuntime
import com.dsx.android.protocol.DualSenseOutputState
import com.dsx.android.protocol.TriggerConfig
import com.dsx.android.protocol.TriggerMode
import com.dsx.android.service.DsxForegroundService
import com.dsx.android.ui.components.PlayStationSymbolsLogo
import com.dsx.android.ui.components.Ps5AnimatedBackdrop
import com.dsx.android.ui.components.Ps5GlassCard
import com.dsx.android.ui.components.Ps5PrimaryPillButton
import com.dsx.android.ui.components.Ps5SecondaryPillButton
import com.dsx.android.ui.theme.Ps5Amber
import com.dsx.android.ui.theme.Ps5Blue
import com.dsx.android.ui.theme.Ps5BlueBright
import com.dsx.android.ui.theme.Ps5GlowCyan
import com.dsx.android.ui.theme.Ps5Success
import com.dsx.android.ui.theme.Ps5TextOnWhite
import com.dsx.android.ui.theme.Ps5TextPrimary
import com.dsx.android.ui.theme.Ps5TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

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

            // Floating photorealistic DualSense hero preview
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
                        "• Микрофон — интерактивный тест ветряка в Astro Demo, BT-рация и захват звука.\n" +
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
                    Text("Шаг 2 из 2 • Выдайте разрешения перед запуском Astro Demo", color = Ps5TextSecondary, fontSize = 11.sp)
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

            // Quick "Grant All Runtime Permissions" button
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
                subtitle = "Для этапа «Подуй в ветряк» в Astro Demo и рации DualSense",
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

            // Live DualSense connection card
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
                    text = "🎮 Запустить Astro's Playroom Demo →",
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

private enum class AstroDemoStage(val titleRu: String, val hintRu: String) {
    BUTTONS(
        "Кнопки и Taptic-отклик",
        "Нажимай △ ○ × □, крестовину или L1/R1 — почувствуй чёткий HD-клик, цвет Lightbar и звук из динамика DualSense!"
    ),
    TRIGGERS(
        "Адаптивные триггеры L2 и R2",
        "Потяни L2 (тяжёлая пружина) и R2 (2-ступенчатый оружейный срыв) до конца, чтобы почувствовать упор и щелчок!"
    ),
    MOTION_BOTS(
        "Гироскоп и боты внутри DualSense",
        "Наклоняй и потряси геймпад (или подвигай стиком) — почувствуй, как боты перекатываются и стучат в левой и правой ручках!"
    ),
    MIC_BLOW(
        "Подуй в микрофон (Ветряк Astro)",
        "Подуй на телефон (или нажми кнопку ветра), чтобы раскрутить ветряк и почувствовать вихрь HD-вибрации!"
    ),
    SURFACES(
        "HD-поверхности и 3 кГц текстуры",
        "Подвигай левым стиком или нажимай на поверхности Astro — сравни ощущения стекла, металла, песка и воды!"
    ),
    TOUCHPAD_LAUNCH(
        "Финал: Выпусти Astro из тачпада!",
        "Нажми ×, кликни тачпад или свайпни вверх по экрану — запусти Astro и войди в DSX Android!"
    )
}

private enum class AstroSurface(val titleRu: String, val rgb: Triple<Int, Int, Int>) {
    GLASS("🧊 Стекло", Triple(130, 235, 255)),
    METAL("⚙️ Металл", Triple(190, 205, 230)),
    SAND("🏜️ Песок", Triple(255, 190, 70)),
    WATER("💧 Вода", Triple(0, 145, 255))
}

private data class MiniBot(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val color: Color
)

@SuppressLint("MissingPermission")
@Composable
fun AstroControllerDemoScreen(onComplete: () -> Unit) {
    val context = LocalContext.current
    val input by DsxRuntime.gamepadInput.collectAsState()
    val deviceInfo by DsxRuntime.controllerManager.deviceInfo.collectAsState()

    var stage by remember { mutableStateOf(AstroDemoStage.BUTTONS) }
    var stageLightbar by remember { mutableStateOf(Triple(0, 130, 255)) }
    var stageDoneFlash by remember { mutableStateOf(false) }

    // Stage 1: Buttons tested
    val testedButtons = remember { mutableStateListOf<String>() }
    var lastPressedSymbol by remember { mutableStateOf("△ ○ × □") }

    // Stage 2: Triggers pulled past click wall
    var l2Completed by remember { mutableStateOf(false) }
    var r2Completed by remember { mutableStateOf(false) }

    // Stage 3: Gyro / Motion bots physics
    var motionEnergy by remember { mutableFloatStateOf(0f) }
    var botFrameTick by remember { mutableIntStateOf(0) }
    val bots = remember {
        List(8) { idx ->
            MiniBot(
                x = 0.2f + (idx % 4) * 0.2f,
                y = 0.35f + (idx / 4) * 0.3f,
                vx = (Random.nextFloat() - 0.5f) * 0.02f,
                vy = (Random.nextFloat() - 0.5f) * 0.02f,
                color = if (idx % 2 == 0) Color(0xFF4FC3F7) else Color(0xFF0070D1)
            )
        }
    }

    // Stage 4: Blow into microphone pinwheel
    var pinwheelAngle by remember { mutableFloatStateOf(0f) }
    var pinwheelSpeed by remember { mutableFloatStateOf(0f) }
    var blowProgress by remember { mutableFloatStateOf(0f) }
    var micLevel by remember { mutableFloatStateOf(0f) }
    var manualBlowHeld by remember { mutableStateOf(false) }

    // Stage 5: Surfaces
    var activeSurface by remember { mutableStateOf(AstroSurface.GLASS) }
    val visitedSurfaces = remember { mutableStateListOf<AstroSurface>() }

    // Stage 6: Finale Astro Launch!
    var astroLaunched by remember { mutableStateOf(false) }
    val launchAnim = remember { Animatable(0f) }

    fun sendDemoReport(
        leftTrigger: TriggerConfig = TriggerConfig(TriggerMode.OFF),
        rightTrigger: TriggerConfig = TriggerConfig(TriggerMode.OFF),
        enableTriggers: Boolean = false,
        rumbleL: Int = 0,
        rumbleR: Int = 0,
        enableRumble: Boolean = false,
        rgb: Triple<Int, Int, Int> = stageLightbar
    ) {
        val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice ?: return
        if (!DsxRuntime.shizukuBridge.status.value.hidHostBound) return
        val pkt = DualSenseOutputState(
            leftTrigger = leftTrigger,
            rightTrigger = rightTrigger,
            enableTriggers = enableTriggers,
            enableRumble = enableRumble,
            useImprovedHdRumble = true,
            rumbleLeft = rumbleL.coerceIn(0, 255),
            rumbleRight = rumbleR.coerceIn(0, 255),
            lightbarRed = rgb.first,
            lightbarGreen = rgb.second,
            lightbarBlue = rgb.third,
            enableLightbar = true,
            playerLeds = 0x04,
            enablePlayerLeds = true
        )
        DsxRuntime.shizukuBridge.sendDualSenseReport(dev, pkt, DsxRuntime.settings.value.transportMode, silent = true)
    }

    // Reset controller neatly when exiting the Astro Demo!
    DisposableEffect(Unit) {
        onDispose {
            BluetoothAudioHub.stopAll()
            sendDemoReport(
                leftTrigger = TriggerConfig(TriggerMode.OFF),
                rightTrigger = TriggerConfig(TriggerMode.OFF),
                enableTriggers = true,
                rumbleL = 0,
                rumbleR = 0,
                enableRumble = true,
                rgb = Triple(0, 112, 209)
            )
        }
    }

    fun advanceStage() {
        val entries = AstroDemoStage.entries
        val nextIdx = stage.ordinal + 1
        if (nextIdx < entries.size) {
            BluetoothAudioHub.playAstroCue(AstroSoundCue.STAGE_CLEAR)
            stage = entries[nextIdx]
        } else {
            onComplete()
        }
    }

    // Configure DualSense hardware whenever stage changes
    LaunchedEffect(stage) {
        stageDoneFlash = false
        when (stage) {
            AstroDemoStage.BUTTONS -> {
                stageLightbar = Triple(0, 140, 255)
                sendDemoReport(enableTriggers = true, rgb = stageLightbar)
            }
            AstroDemoStage.TRIGGERS -> {
                stageLightbar = Triple(255, 130, 0)
                sendDemoReport(
                    leftTrigger = TriggerConfig(TriggerMode.RESISTANCE, startPosition = 18, force = 235),
                    rightTrigger = TriggerConfig(TriggerMode.SDK_WEAPON, startPosition = 48, endPosition = 165, force = 255),
                    enableTriggers = true,
                    rgb = stageLightbar
                )
            }
            AstroDemoStage.MOTION_BOTS -> {
                stageLightbar = Triple(79, 195, 247)
                sendDemoReport(enableTriggers = true, rgb = stageLightbar)
            }
            AstroDemoStage.MIC_BLOW -> {
                stageLightbar = Triple(0, 210, 255)
                sendDemoReport(enableTriggers = true, rgb = stageLightbar)
            }
            AstroDemoStage.SURFACES -> {
                stageLightbar = AstroSurface.GLASS.rgb
                sendDemoReport(enableTriggers = true, rgb = stageLightbar)
            }
            AstroDemoStage.TOUCHPAD_LAUNCH -> {
                stageLightbar = Triple(0, 112, 255)
                sendDemoReport(enableTriggers = true, rgb = stageLightbar)
            }
        }
    }

    // Stage 1 logic: react to any DualSense button press!
    LaunchedEffect(
        stage,
        input.cross, input.circle, input.square, input.triangle,
        input.l1, input.r1, input.dpadUp, input.dpadDown, input.dpadLeft, input.dpadRight
    ) {
        if (stage != AstroDemoStage.BUTTONS) return@LaunchedEffect
        val hit: Pair<String, Triple<Int, Int, Int>>? = when {
            input.cross -> "✕" to Triple(50, 140, 255)
            input.circle -> "○" to Triple(255, 65, 85)
            input.square -> "□" to Triple(235, 100, 220)
            input.triangle -> "△" to Triple(46, 229, 157)
            input.l1 -> "L1" to Triple(86, 204, 242)
            input.r1 -> "R1" to Triple(86, 204, 242)
            input.dpadUp -> "↑" to Triple(255, 210, 60)
            input.dpadDown -> "↓" to Triple(255, 210, 60)
            input.dpadLeft -> "←" to Triple(255, 210, 60)
            input.dpadRight -> "→" to Triple(255, 210, 60)
            else -> null
        }
        if (hit != null) {
            val (sym, col) = hit
            lastPressedSymbol = sym
            stageLightbar = col
            if (!testedButtons.contains(sym)) testedButtons.add(sym)
            sendDemoReport(rumbleL = 60, rumbleR = 190, enableRumble = true, rgb = col)
            BluetoothAudioHub.playAstroCue(AstroSoundCue.BUTTON_POP, pitchShift = 0.85 + (testedButtons.size * 0.08))
            delay(36)
            sendDemoReport(rumbleL = 0, rumbleR = 0, enableRumble = true, rgb = col)
            if (testedButtons.size >= 5 && !stageDoneFlash) {
                stageDoneFlash = true
                delay(550)
                advanceStage()
            }
        }
    }

    // Stage 2 logic: pull L2 and R2 past the adaptive trigger click wall!
    LaunchedEffect(stage, input.l2, input.r2) {
        if (stage != AstroDemoStage.TRIGGERS) return@LaunchedEffect
        if (input.l2 >= 0.82f && !l2Completed) {
            l2Completed = true
            stageLightbar = Triple(46, 229, 157)
            sendDemoReport(
                leftTrigger = TriggerConfig(TriggerMode.RESISTANCE, startPosition = 18, force = 235),
                rightTrigger = TriggerConfig(TriggerMode.SDK_WEAPON, startPosition = 48, endPosition = 165, force = 255),
                enableTriggers = true,
                rumbleL = 220,
                rumbleR = 90,
                enableRumble = true,
                rgb = stageLightbar
            )
            BluetoothAudioHub.playAstroCue(AstroSoundCue.TRIGGER_SNAP, pitchShift = 0.9)
            delay(60)
            sendDemoReport(
                leftTrigger = TriggerConfig(TriggerMode.RESISTANCE, startPosition = 18, force = 235),
                rightTrigger = TriggerConfig(TriggerMode.SDK_WEAPON, startPosition = 48, endPosition = 165, force = 255),
                enableTriggers = true,
                rumbleL = 0,
                rumbleR = 0,
                enableRumble = true,
                rgb = stageLightbar
            )
        }
        if (input.r2 >= 0.82f && !r2Completed) {
            r2Completed = true
            stageLightbar = Triple(86, 204, 242)
            sendDemoReport(
                leftTrigger = TriggerConfig(TriggerMode.RESISTANCE, startPosition = 18, force = 235),
                rightTrigger = TriggerConfig(TriggerMode.SDK_WEAPON, startPosition = 48, endPosition = 165, force = 255),
                enableTriggers = true,
                rumbleL = 110,
                rumbleR = 255,
                enableRumble = true,
                rgb = stageLightbar
            )
            BluetoothAudioHub.playAstroCue(AstroSoundCue.TRIGGER_SNAP, pitchShift = 1.15)
            delay(60)
            sendDemoReport(
                leftTrigger = TriggerConfig(TriggerMode.RESISTANCE, startPosition = 18, force = 235),
                rightTrigger = TriggerConfig(TriggerMode.SDK_WEAPON, startPosition = 48, endPosition = 165, force = 255),
                enableTriggers = true,
                rumbleL = 0,
                rumbleR = 0,
                enableRumble = true,
                rgb = stageLightbar
            )
        }
        if (l2Completed && r2Completed && !stageDoneFlash) {
            stageDoneFlash = true
            delay(650)
            advanceStage()
        }
    }

    // Stage 3 logic: Real DualSense Gyroscope + Mini-Bot rattling physics + stereo L/R HD impacts!
    LaunchedEffect(stage) {
        if (stage != AstroDemoStage.MOTION_BOTS) return@LaunchedEffect
        var lastHapticMs = 0L
        while (isActive && stage == AstroDemoStage.MOTION_BOTS) {
            val dev = DsxRuntime.controllerManager.deviceInfo.value
            val inp = DsxRuntime.gamepadInput.value
            val gx = (dev.gyroY * 0.012f) + (inp.leftStickX * 0.018f) + (inp.rightStickX * 0.018f)
            val gy = (dev.gyroX * 0.012f) + (inp.leftStickY * 0.018f) + 0.002f
            val shakeMag = abs(dev.gyroX) + abs(dev.gyroY) + abs(dev.gyroZ) + abs(inp.leftStickX) * 2.2f

            var hitLeft = false
            var hitRight = false
            for (b in bots) {
                b.vx = (b.vx + gx).coerceIn(-0.07f, 0.07f) * 0.94f
                b.vy = (b.vy + gy).coerceIn(-0.07f, 0.07f) * 0.94f
                b.x += b.vx
                b.y += b.vy
                if (b.x < 0.08f) {
                    b.x = 0.08f
                    if (abs(b.vx) > 0.014f) hitLeft = true
                    b.vx = abs(b.vx) * 0.78f
                } else if (b.x > 0.92f) {
                    b.x = 0.92f
                    if (abs(b.vx) > 0.014f) hitRight = true
                    b.vx = -abs(b.vx) * 0.78f
                }
                if (b.y < 0.14f) {
                    b.y = 0.14f; b.vy = abs(b.vy) * 0.75f
                } else if (b.y > 0.86f) {
                    b.y = 0.86f; b.vy = -abs(b.vy) * 0.75f
                }
            }

            if (shakeMag > 0.8f) {
                motionEnergy = (motionEnergy + shakeMag * 0.012f).coerceIn(0f, 1f)
            }

            val now = System.currentTimeMillis()
            if ((hitLeft || hitRight) && now - lastHapticMs > 95L) {
                lastHapticMs = now
                val lAmp = if (hitLeft) 185 else 25
                val rAmp = if (hitRight) 185 else 25
                sendDemoReport(rumbleL = lAmp, rumbleR = rAmp, enableRumble = true, rgb = stageLightbar)
                if (now % 3 == 0L) BluetoothAudioHub.playAstroCue(AstroSoundCue.BOT_CLINK, pitchShift = if (hitLeft) 0.92 else 1.12)
                delay(28)
                sendDemoReport(rumbleL = 0, rumbleR = 0, enableRumble = true, rgb = stageLightbar)
            }

            botFrameTick++
            if (motionEnergy >= 1f && !stageDoneFlash) {
                stageDoneFlash = true
                delay(450)
                advanceStage()
                break
            }
            delay(33)
        }
    }

    // Stage 4 logic: Real Microphone blowing into the Astro Pinwheel!
    LaunchedEffect(stage) {
        if (stage != AstroDemoStage.MIC_BLOW) return@LaunchedEffect
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        withContext(Dispatchers.IO) {
            var recorder: AudioRecord? = null
            if (hasMic) {
                val sr = 16000
                val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(1024)
                recorder = runCatching {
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
                }.getOrNull()
                runCatching { recorder?.startRecording() }
            }

            val buf = ShortArray(512)
            var tick = 0
            try {
                while (isActive && stage == AstroDemoStage.MIC_BLOW) {
                    var level = 0f
                    if (recorder != null) {
                        val read = recorder.read(buf, 0, buf.size)
                        if (read > 0) {
                            var sum = 0.0
                            for (i in 0 until read) {
                                val n = buf[i] / 32768.0
                                sum += n * n
                            }
                            level = (sqrt(sum / read).toFloat() * 4.5f).coerceIn(0f, 1f)
                        }
                    } else {
                        delay(32)
                    }
                    if (manualBlowHeld) level = maxOf(level, 0.85f)

                    micLevel = level
                    val wind = (level - 0.14f).coerceAtLeast(0f)
                    pinwheelSpeed = (pinwheelSpeed * 0.92f + wind * 28f).coerceIn(0f, 34f)
                    pinwheelAngle = (pinwheelAngle + pinwheelSpeed) % 360f
                    if (wind > 0.05f) {
                        blowProgress = (blowProgress + wind * 0.022f).coerceIn(0f, 1f)
                    }

                    tick++
                    if (tick % 2 == 0) {
                        val amp = (pinwheelSpeed / 34f * 200f).toInt().coerceIn(0, 210)
                        val cyan = (150 + blowProgress * 105).toInt().coerceIn(0, 255)
                        val col = Triple((blowProgress * 160).toInt(), cyan, 255)
                        stageLightbar = col
                        sendDemoReport(rumbleL = amp / 2, rumbleR = amp, enableRumble = true, rgb = col)
                    }

                    if (blowProgress >= 1f && !stageDoneFlash) {
                        stageDoneFlash = true
                        sendDemoReport(rumbleL = 0, rumbleR = 0, enableRumble = true)
                        withContext(Dispatchers.Main) {
                            delay(450)
                            advanceStage()
                        }
                        break
                    }
                }
            } finally {
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
                sendDemoReport(rumbleL = 0, rumbleR = 0, enableRumble = true)
            }
        }
    }

    // Stage 5 logic: Astro 4 Tactile Surfaces via Left Stick or tap!
    LaunchedEffect(stage, input.leftStickX, activeSurface) {
        if (stage != AstroDemoStage.SURFACES) return@LaunchedEffect
        val stickMapped = when {
            input.leftStickX < -0.55f -> AstroSurface.GLASS
            input.leftStickX in -0.55f..-0.12f -> AstroSurface.METAL
            input.leftStickX in 0.12f..0.55f -> AstroSurface.SAND
            input.leftStickX > 0.55f -> AstroSurface.WATER
            else -> activeSurface
        }
        if (stickMapped != activeSurface) activeSurface = stickMapped
        if (!visitedSurfaces.contains(activeSurface)) visitedSurfaces.add(activeSurface)
        stageLightbar = activeSurface.rgb
    }

    LaunchedEffect(stage, activeSurface) {
        if (stage != AstroDemoStage.SURFACES) return@LaunchedEffect
        while (isActive && stage == AstroDemoStage.SURFACES) {
            when (activeSurface) {
                AstroSurface.GLASS -> {
                    sendDemoReport(rumbleL = 0, rumbleR = 135, enableRumble = true, rgb = activeSurface.rgb)
                    delay(22)
                    sendDemoReport(rumbleL = 0, rumbleR = 0, enableRumble = true, rgb = activeSurface.rgb)
                    delay(175)
                }
                AstroSurface.METAL -> {
                    sendDemoReport(rumbleL = 165, rumbleR = 215, enableRumble = true, rgb = activeSurface.rgb)
                    delay(35)
                    sendDemoReport(rumbleL = 0, rumbleR = 0, enableRumble = true, rgb = activeSurface.rgb)
                    delay(210)
                }
                AstroSurface.SAND -> {
                    val r = Random.nextInt(70, 155)
                    sendDemoReport(rumbleL = Random.nextInt(15, 55), rumbleR = r, enableRumble = true, rgb = activeSurface.rgb)
                    delay(24)
                    sendDemoReport(rumbleL = 0, rumbleR = 0, enableRumble = true, rgb = activeSurface.rgb)
                    delay(38)
                }
                AstroSurface.WATER -> {
                    val wave = ((sin(System.currentTimeMillis() / 160.0) + 1.0) * 0.5).toFloat()
                    sendDemoReport(
                        rumbleL = (45 + wave * 115).toInt(),
                        rumbleR = (45 + (1f - wave) * 115).toInt(),
                        enableRumble = true,
                        rgb = activeSurface.rgb
                    )
                    delay(55)
                }
            }
        }
    }

    // Stage 6 logic: Finale Launch on Cross / Touchpad / Swipe Up!
    fun triggerAstroLaunch() {
        if (astroLaunched) return
        astroLaunched = true
    }

    LaunchedEffect(stage, input.cross, input.touchpadClick) {
        if (stage == AstroDemoStage.TOUCHPAD_LAUNCH && (input.cross || input.touchpadClick)) {
            triggerAstroLaunch()
        }
    }

    LaunchedEffect(astroLaunched) {
        if (!astroLaunched) return@LaunchedEffect
        BluetoothAudioHub.playAstroCue(AstroSoundCue.ASTRO_LAUNCH)
        // Rising HD vibration crescendo + bright celebration Lightbar
        sendDemoReport(rumbleL = 110, rumbleR = 170, enableRumble = true, rgb = Triple(86, 204, 242))
        launchAnim.animateTo(1f, animationSpec = tween(1450, easing = FastOutSlowInEasing))
        sendDemoReport(rumbleL = 220, rumbleR = 255, enableRumble = true, rgb = Triple(255, 255, 255))
        delay(120)
        sendDemoReport(rumbleL = 0, rumbleR = 0, enableRumble = true, rgb = Triple(0, 112, 209))
        delay(450)
        onComplete()
    }

    // Smooth 3D tilt driven by real DualSense Gyroscope + sticks
    val tiltX by animateFloatAsState(
        targetValue = (deviceInfo.gyroX * 9f + input.leftStickY * 14f).coerceIn(-22f, 22f),
        animationSpec = tween(110),
        label = "tiltX"
    )
    val tiltY by animateFloatAsState(
        targetValue = (deviceInfo.gyroY * 11f + input.leftStickX * 16f).coerceIn(-25f, 25f),
        animationSpec = tween(110),
        label = "tiltY"
    )

    val lightColor = Color(stageLightbar.first, stageLightbar.second, stageLightbar.third)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF0A1428),
                        Color(0xFF0D2149),
                        Color(0xFF081020)
                    )
                )
            )
            .pointerInput(stage) {
                detectVerticalDragGestures { _, dragAmount ->
                    if (stage == AstroDemoStage.TOUCHPAD_LAUNCH && dragAmount < -18f) {
                        triggerAstroLaunch()
                    }
                }
            }
    ) {
        // Subtle Astro Playroom radiant studio aura
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(lightColor.copy(alpha = 0.28f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.44f),
                    radius = size.maxDimension * 0.52f
                )
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            // Top bar: Astro Playroom Demo title + Skip
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlayStationSymbolsLogo()
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "ASTRO DEMO",
                        color = Color.White,
                        fontWeight = FontWeight.Light,
                        fontSize = 14.sp,
                        letterSpacing = 2.5.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                        .clickable(onClick = onComplete)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text("Пропустить", color = Color.White, fontSize = 11.sp)
                }
            }

            Spacer(Modifier.height(10.dp))

            // 6 Stage Progress Dots
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AstroDemoStage.entries.forEach { st ->
                    val done = st.ordinal < stage.ordinal
                    val active = st == stage
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                when {
                                    active -> Color.White
                                    done -> Ps5GlowCyan
                                    else -> Color.White.copy(alpha = 0.18f)
                                }
                            )
                            .clickable { stage = st }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = stage.titleRu,
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stage.hintRu,
                color = Ps5TextSecondary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                lineHeight = 16.sp,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            Spacer(Modifier.height(10.dp))

            // Interactive Center Stage (3D DualSense + Stage Visuals!)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                // Stage 4: Animated PlayStation Pinwheel above the DualSense!
                if (stage == AstroDemoStage.MIC_BLOW) {
                    Canvas(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 6.dp)
                            .size(118.dp)
                    ) {
                        val c = center
                        val bladeLen = size.minDimension * 0.42f
                        val colors = listOf(Color(0xFF4FC3F7), Color(0xFF0070D1), Color(0xFF2EE59D), Color(0xFFFF5A6E))
                        rotate(degrees = pinwheelAngle, pivot = c) {
                            for (i in 0 until 4) {
                                rotate(degrees = i * 90f, pivot = c) {
                                    val p = Path().apply {
                                        moveTo(c.x, c.y)
                                        lineTo(c.x + bladeLen * 0.35f, c.y - bladeLen * 0.38f)
                                        lineTo(c.x, c.y - bladeLen)
                                        lineTo(c.x - bladeLen * 0.25f, c.y - bladeLen * 0.45f)
                                        close()
                                    }
                                    drawPath(p, color = colors[i].copy(alpha = 0.92f))
                                }
                            }
                        }
                        drawCircle(Color.White, radius = 9f, center = c)
                    }
                }

                // Stage 2: Left & Right animated spring resistance meters
                if (stage == AstroDemoStage.TRIGGERS) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        TriggerSpringMeter("L2 Пружина", input.l2, l2Completed, Ps5GlowCyan)
                        TriggerSpringMeter("R2 Оружие", input.r2, r2Completed, Ps5Amber)
                    }
                }

                // Floating 3D Photorealistic DualSense
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .aspectRatio(1024f / 727f)
                        .graphicsLayer {
                            rotationX = tiltX
                            rotationY = tiltY
                            cameraDistance = 12f * density
                        }
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.dualsense_base),
                        contentDescription = "DualSense 3D",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Live Lightbar Glow + Stage-Specific Overlay on the Controller!
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        // Luminous Lightbar edges matching real controller
                        drawLine(
                            color = lightColor,
                            start = Offset(w * 0.335f, h * 0.10f),
                            end = Offset(w * 0.357f, h * 0.42f),
                            strokeWidth = w * 0.014f,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = lightColor,
                            start = Offset(w * 0.665f, h * 0.10f),
                            end = Offset(w * 0.643f, h * 0.42f),
                            strokeWidth = w * 0.014f,
                            cap = StrokeCap.Round
                        )

                        // Stage 3: Transparent Astro Bot Chamber inside the Touchpad!
                        if (stage == AstroDemoStage.MOTION_BOTS) {
                            val _tick = botFrameTick // force redraw each physics step
                            val boxLeft = w * 0.355f
                            val boxTop = h * 0.12f
                            val boxW = w * 0.29f
                            val boxH = h * 0.28f
                            drawRoundRect(
                                color = Color(0xCC061630),
                                topLeft = Offset(boxLeft, boxTop),
                                size = Size(boxW, boxH),
                                cornerRadius = CornerRadius(18f, 18f)
                            )
                            drawRoundRect(
                                color = Ps5GlowCyan.copy(alpha = 0.7f),
                                topLeft = Offset(boxLeft, boxTop),
                                size = Size(boxW, boxH),
                                cornerRadius = CornerRadius(18f, 18f),
                                style = Stroke(width = 3f)
                            )
                            for (b in bots) {
                                val bx = boxLeft + b.x * boxW
                                val by = boxTop + b.y * boxH
                                // Tiny adorable Astro Bot head + visor
                                drawCircle(Color.White, radius = w * 0.022f, center = Offset(bx, by))
                                drawCircle(Color(0xFF0A1428), radius = w * 0.014f, center = Offset(bx, by))
                                drawCircle(b.color, radius = w * 0.005f, center = Offset(bx - w * 0.005f, by))
                                drawCircle(b.color, radius = w * 0.005f, center = Offset(bx + w * 0.005f, by))
                            }
                        }

                        // Stage 6: Astro Bot Rocket Launch out of the Touchpad!
                        if (stage == AstroDemoStage.TOUCHPAD_LAUNCH) {
                            val p = launchAnim.value
                            val astroX = w * 0.50f
                            val astroY = h * (0.26f - p * 0.95f)
                            // Rocket trail & PlayStation confetti sparks
                            if (p > 0.02f) {
                                drawLine(
                                    brush = Brush.verticalGradient(listOf(Ps5GlowCyan, Color.Transparent)),
                                    start = Offset(astroX, astroY + h * 0.05f),
                                    end = Offset(astroX, h * 0.28f),
                                    strokeWidth = w * 0.035f,
                                    cap = StrokeCap.Round
                                )
                                for (k in 0 until 12) {
                                    val ang = (k / 12f) * 2f * PI.toFloat() + p * 3f
                                    val rad = p * w * 0.42f
                                    val sx = astroX + cos(ang) * rad
                                    val sy = astroY + sin(ang) * rad * 0.65f
                                    val sparkCol = listOf(Ps5GlowCyan, Ps5Success, Color(0xFFFF5A6E), Color.White)[k % 4]
                                    drawCircle(sparkCol.copy(alpha = (1f - p * 0.7f)), radius = 6f, center = Offset(sx, sy))
                                }
                            }
                            // Cute glowing Astro Bot silhouette!
                            drawAstroBot(center = Offset(astroX, astroY), scale = w * 0.075f)
                        }
                    }
                }

                // Stage 1: Large glowing symbol feedback badge
                if (stage == AstroDemoStage.BUTTONS) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xCC0A1326))
                            .border(1.5.dp, lightColor, RoundedCornerShape(50))
                            .padding(horizontal = 18.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "$lastPressedSymbol   (${testedButtons.size} / 5)",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Stage-Specific Bottom Control Card
            Ps5GlassCard(focused = true, paddingDp = 12) {
                when (stage) {
                    AstroDemoStage.BUTTONS -> {
                        LinearProgressIndicator(
                            progress = { (testedButtons.size / 5f).coerceIn(0f, 1f) },
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Ps5SecondaryPillButton("Тест клика", modifier = Modifier.weight(1f)) {
                                BluetoothAudioHub.playAstroCue(AstroSoundCue.BUTTON_POP)
                                sendDemoReport(rumbleL = 60, rumbleR = 190, enableRumble = true)
                            }
                            Ps5PrimaryPillButton("Далее →", modifier = Modifier.weight(1f)) { advanceStage() }
                        }
                    }

                    AstroDemoStage.TRIGGERS -> {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                if (l2Completed) "L2 Пружина ✓" else "Нажми L2 до упора (${(input.l2 * 100).toInt()}%)",
                                color = if (l2Completed) Ps5Success else Ps5GlowCyan,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                if (r2Completed) "R2 Срыв ✓" else "Нажми R2 до щелчка (${(input.r2 * 100).toInt()}%)",
                                color = if (r2Completed) Ps5Success else Ps5Amber,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Ps5PrimaryPillButton("Далее →", onClick = { advanceStage() })
                    }

                    AstroDemoStage.MOTION_BOTS -> {
                        Text("Энергия встряски: ${(motionEnergy * 100).toInt()}%", color = Ps5GlowCyan, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { motionEnergy },
                            color = Ps5GlowCyan,
                            trackColor = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Ps5SecondaryPillButton("Встряхнуть", modifier = Modifier.weight(1f)) {
                                motionEnergy = (motionEnergy + 0.35f).coerceIn(0f, 1f)
                                bots.forEach { it.vx = (Random.nextFloat() - 0.5f) * 0.12f; it.vy = -0.05f }
                                BluetoothAudioHub.playAstroCue(AstroSoundCue.BOT_CLINK)
                            }
                            Ps5PrimaryPillButton("Далее →", modifier = Modifier.weight(1f)) { advanceStage() }
                        }
                    }

                    AstroDemoStage.MIC_BLOW -> {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Сила ветра (мик): ${(micLevel * 100).toInt()}%", color = Ps5GlowCyan, fontSize = 12.sp)
                            Text("Ветряк: ${(blowProgress * 100).toInt()}%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { blowProgress },
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Ps5SecondaryPillButton(
                                text = if (manualBlowHeld) "Дует 💨" else "Подуть",
                                icon = Icons.Default.Air,
                                selected = manualBlowHeld,
                                modifier = Modifier.weight(1f),
                                onClick = { manualBlowHeld = !manualBlowHeld }
                            )
                            Ps5PrimaryPillButton("Далее →", modifier = Modifier.weight(1f)) { advanceStage() }
                        }
                    }

                    AstroDemoStage.SURFACES -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            AstroSurface.entries.forEach { surf ->
                                val sel = activeSurface == surf
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (sel) Color.White else Color.White.copy(alpha = 0.08f))
                                        .clickable { activeSurface = surf }
                                        .padding(vertical = 8.dp, horizontal = 4.dp)
                                ) {
                                    Text(
                                        surf.titleRu,
                                        color = if (sel) Ps5TextOnWhite else Color.White,
                                        fontSize = 10.5.sp,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Ps5PrimaryPillButton("К финалу →", onClick = { advanceStage() })
                    }

                    AstroDemoStage.TOUCHPAD_LAUNCH -> {
                        Ps5PrimaryPillButton(
                            text = if (astroLaunched) "🚀 Astro запущен! Входим в DSX..." else "🚀 Выпустить Astro (✕ / Свайп вверх)",
                            onClick = { triggerAstroLaunch() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TriggerSpringMeter(label: String, value: Float, done: Boolean, accent: Color) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xAA0A1326))
            .border(1.dp, if (done) Ps5Success else accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            if (done) "$label ✓" else label,
            color = if (done) Ps5Success else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(90.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.14f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(value.coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (done) Ps5Success else accent)
            )
        }
    }
}

private fun DrawScope.drawAstroBot(center: Offset, scale: Float) {
    // Blue cape behind
    drawOval(
        color = Ps5BlueBright,
        topLeft = Offset(center.x - scale * 0.72f, center.y + scale * 0.15f),
        size = Size(scale * 1.44f, scale * 1.15f)
    )
    // White robot body
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(center.x - scale * 0.55f, center.y + scale * 0.25f),
        size = Size(scale * 1.1f, scale * 0.9f),
        cornerRadius = CornerRadius(scale * 0.4f, scale * 0.4f)
    )
    // Helmet head
    drawCircle(Color.White, radius = scale * 0.72f, center = Offset(center.x, center.y - scale * 0.28f))
    // Dark visor face
    drawRoundRect(
        color = Color(0xFF0A1428),
        topLeft = Offset(center.x - scale * 0.52f, center.y - scale * 0.62f),
        size = Size(scale * 1.04f, scale * 0.64f),
        cornerRadius = CornerRadius(scale * 0.30f, scale * 0.30f)
    )
    // Happy glowing cyan eyes!
    drawCircle(Ps5GlowCyan, radius = scale * 0.14f, center = Offset(center.x - scale * 0.22f, center.y - scale * 0.30f))
    drawCircle(Ps5GlowCyan, radius = scale * 0.14f, center = Offset(center.x + scale * 0.22f, center.y - scale * 0.30f))
    // Antenna
    drawLine(
        color = Color.White,
        start = Offset(center.x, center.y - scale * 0.98f),
        end = Offset(center.x, center.y - scale * 1.32f),
        strokeWidth = scale * 0.10f,
        cap = StrokeCap.Round
    )
    drawCircle(Ps5GlowCyan, radius = scale * 0.12f, center = Offset(center.x, center.y - scale * 1.38f))
}
