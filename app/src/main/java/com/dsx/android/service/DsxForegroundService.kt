package com.dsx.android.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.dsx.android.MainActivity
import com.dsx.android.controller.BluetoothAudioHub
import com.dsx.android.controller.BluetoothSpeaker0x36Engine
import com.dsx.android.controller.HapticDriverMode
import com.dsx.android.controller.HdHapticsEngine
import com.dsx.android.controller.WaveHaptics0x32Engine
import com.dsx.android.data.DsxRuntime
import com.dsx.android.data.LightbarAnimationMode
import com.dsx.android.game.GameProfileEngine
import com.dsx.android.game.TombRaiderHudDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.math.sqrt

class DsxForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "dsx_android_service"
        private const val NOTIFICATION_ID = 4201

        const val ACTION_START_BACKGROUND = "com.dsx.android.action.START_BACKGROUND"
        const val ACTION_START_AUDIO_HAPTICS = "com.dsx.android.action.START_AUDIO_HAPTICS"
        const val ACTION_STOP_AUDIO_HAPTICS = "com.dsx.android.action.STOP_AUDIO_HAPTICS"
        const val ACTION_START_HUD_VISION = "com.dsx.android.action.START_HUD_VISION"
        const val ACTION_STOP_HUD_VISION = "com.dsx.android.action.STOP_HUD_VISION"
        const val ACTION_START_INTERCOM = "com.dsx.android.action.START_INTERCOM"
        const val ACTION_STOP_INTERCOM = "com.dsx.android.action.STOP_INTERCOM"
        const val ACTION_STOP_ALL = "com.dsx.android.action.STOP_ALL"

        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        @Volatile
        var isServiceRunning: Boolean = false
            private set

        /**
         * Safely ensures the Foreground Service is running WITHOUT ever downgrading
         * an active MediaProjection (Audio-to-Haptics / BT Speaker) or Microphone (Intercom) session!
         */
        fun ensureRunning(context: Context) {
            if (isServiceRunning) return
            startBackground(context)
        }

        fun startBackground(context: Context) {
            val intent = Intent(context.applicationContext, DsxForegroundService::class.java).apply {
                action = ACTION_START_BACKGROUND
            }
            runCatching {
                context.applicationContext.startForegroundService(intent)
            }.onFailure {
                DsxRuntime.shizukuBridge.log("Не удалось запустить FGS (фон): ${it.javaClass.simpleName}: ${it.message}")
            }
        }

        fun startAudioHaptics(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context.applicationContext, DsxForegroundService::class.java).apply {
                action = ACTION_START_AUDIO_HAPTICS
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            runCatching {
                context.applicationContext.startForegroundService(intent)
            }.onFailure {
                DsxRuntime.shizukuBridge.log("Не удалось запустить FGS Audio: ${it.javaClass.simpleName}: ${it.message}")
            }
        }

        fun stopAudioHaptics(context: Context) {
            val intent = Intent(context.applicationContext, DsxForegroundService::class.java).apply {
                action = ACTION_STOP_AUDIO_HAPTICS
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun startHudVision(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context.applicationContext, DsxForegroundService::class.java).apply {
                action = ACTION_START_HUD_VISION
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            runCatching {
                context.applicationContext.startForegroundService(intent)
            }.onFailure {
                DsxRuntime.shizukuBridge.log("Не удалось запустить HUD Vision: ${it.javaClass.simpleName}: ${it.message}")
            }
        }

        fun stopHudVision(context: Context) {
            if (!isServiceRunning) return
            val intent = Intent(context.applicationContext, DsxForegroundService::class.java).apply {
                action = ACTION_STOP_HUD_VISION
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun setIntercomActive(context: Context, active: Boolean) {
            val intent = Intent(context.applicationContext, DsxForegroundService::class.java).apply {
                action = if (active) ACTION_START_INTERCOM else ACTION_STOP_INTERCOM
            }
            runCatching {
                if (active) context.applicationContext.startForegroundService(intent)
                else if (isServiceRunning) context.applicationContext.startService(intent)
            }
        }

        fun stopAll(context: Context) {
            val intent = Intent(context.applicationContext, DsxForegroundService::class.java).apply {
                action = ACTION_STOP_ALL
            }
            runCatching { context.applicationContext.startService(intent) }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var lightJob: Job? = null
    private var keepAliveJob: Job? = null
    private var audioJob: Job? = null
    private var hudVisionJob: Job? = null
    private var mediaProjection: MediaProjection? = null
    private var mediaProjectionCallback: MediaProjection.Callback? = null
    private var hudVirtualDisplay: VirtualDisplay? = null
    private var hudImageReader: ImageReader? = null
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile
    private var mediaProjectionActive = false

    @Volatile
    private var hudVisionRunning = false

    @Volatile
    private var intercomActive = false

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        DsxRuntime.init(applicationContext)
        createNotificationChannel()
        acquireCpuWakeLock()
        DsxRuntime.shizukuBridge.log("FGS создан (фоновый движок DSX)")
    }

    private fun acquireCpuWakeLock() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DSXAndroid::BackgroundGuard").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseCpuWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isServiceRunning = true
        when (intent?.action) {
            ACTION_START_AUDIO_HAPTICS -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                mediaProjectionActive = true
                promoteForeground(subtitle = "Audio-to-Haptics / BT Динамик активны")
                ensureLightAnimationLoop()
                ensureUniversalKeepAliveLoop()
                if (resultCode == Activity.RESULT_OK && resultData != null) {
                    startAudioCapture(resultCode, resultData)
                } else {
                    mediaProjectionActive = false
                    DsxRuntime.shizukuBridge.log("Audio-to-Haptics: не получено разрешение MediaProjection")
                }
            }

            ACTION_STOP_AUDIO_HAPTICS -> {
                stopAudioCapture(releaseProjectionIfUnused = !hudVisionRunning)
                promoteForeground(subtitle = buildCurrentSubtitle())
            }

            ACTION_START_HUD_VISION -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                mediaProjectionActive = true
                promoteForeground(subtitle = "Tomb Raider HUD Vision + DualSense")
                ensureLightAnimationLoop()
                ensureUniversalKeepAliveLoop()
                if (resultCode == Activity.RESULT_OK && resultData != null) {
                    startHudVisionCapture(resultCode, resultData)
                } else if (mediaProjection != null) {
                    startHudVisionLoopWithProjection(mediaProjection!!)
                } else {
                    if (audioJob?.isActive != true) mediaProjectionActive = false
                    DsxRuntime.shizukuBridge.log("HUD Vision: не получено разрешение MediaProjection")
                }
            }

            ACTION_STOP_HUD_VISION -> {
                stopHudVisionCapture(releaseProjectionIfUnused = (audioJob?.isActive != true))
                promoteForeground(subtitle = buildCurrentSubtitle())
            }

            ACTION_START_INTERCOM -> {
                intercomActive = true
                promoteForeground(subtitle = "BT Рация DualSense активна")
                ensureLightAnimationLoop()
                ensureUniversalKeepAliveLoop()
            }

            ACTION_STOP_INTERCOM -> {
                intercomActive = false
                promoteForeground(subtitle = buildCurrentSubtitle())
            }

            ACTION_STOP_ALL -> {
                stopHudVisionCapture(releaseProjectionIfUnused = false)
                stopAudioCapture(releaseProjectionIfUnused = true)
                intercomActive = false
                lightJob?.cancel()
                lightJob = null
                keepAliveJob?.cancel()
                keepAliveJob = null
                releaseCpuWakeLock()
                isServiceRunning = false
                DsxRuntime.updateSettings {
                    it.copy(
                        backgroundServiceRunning = false,
                        audioHapticsEnabled = false,
                        fgsStatusText = "Остановлен"
                    )
                }
                DsxRuntime.shizukuBridge.log("FGS остановлен пользователем")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            else -> {
                // CRITICAL FIX: NEVER downgrade active MediaProjection or Intercom when ACTION_START_BACKGROUND arrives!
                promoteForeground(subtitle = buildCurrentSubtitle())
                ensureLightAnimationLoop()
                ensureUniversalKeepAliveLoop()
            }
        }

        DsxRuntime.updateSettings { it.copy(backgroundServiceRunning = true) }
        return START_STICKY
    }

    private fun buildCurrentSubtitle(): String {
        return when {
            mediaProjectionActive -> "Audio-to-Haptics / BT Динамик активны"
            intercomActive -> "BT Рация DualSense активна"
            GameProfileEngine.state.value.activeGame != null -> {
                val g = GameProfileEngine.state.value
                "${g.activeGame?.title} · ${g.activeWeapon?.shortLabel ?: "Активен"}"
            }
            else -> "Защита профиля DualSense в фоне"
        }
    }

    /**
     * Dynamically calculates the exact legal Android 14/15/16 Foreground Service bitmask based on
     * currently granted runtime permissions so startForeground() NEVER crashes with SecurityException!
     */
    private fun promoteForeground(subtitle: String) {
        val notification = buildNotification(subtitle)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification)
            DsxRuntime.updateSettings { it.copy(fgsStatusText = "OK (legacy)") }
            return
        }

        val hasBtConnect = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        var type = 0
        val labels = mutableListOf<String>()

        if (hasBtConnect) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            labels.add("BT")
        }
        if (mediaProjectionActive) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            labels.add("AUDIO")
        }
        if (intercomActive && hasMic) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            labels.add("MIC")
        }
        type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        labels.add("MEDIA")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            labels.add("SPECIAL")
        }

        val primaryOk = runCatching {
            startForeground(NOTIFICATION_ID, notification, type)
            true
        }.onFailure { err ->
            DsxRuntime.shizukuBridge.log("FGS startForeground(${labels.joinToString("+")}) ошибка: ${err.javaClass.simpleName}: ${err.message}")
        }.getOrDefault(false)

        if (primaryOk) {
            val statusStr = "OK [${labels.joinToString("+")}]"
            if (DsxRuntime.settings.value.fgsStatusText != statusStr) {
                DsxRuntime.shizukuBridge.log("FGS активен: $statusStr")
            }
            DsxRuntime.updateSettings { it.copy(fgsStatusText = statusStr, backgroundServiceRunning = true) }
            return
        }

        // Safe fallback #1: MEDIA_PLAYBACK (+ MEDIA_PROJECTION if needed)
        val fallbackType = if (mediaProjectionActive) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        }

        runCatching {
            startForeground(NOTIFICATION_ID, notification, fallbackType)
            val fbStatus = "OK [FALLBACK]"
            DsxRuntime.shizukuBridge.log("FGS переключён на резервный тип: $fbStatus")
            DsxRuntime.updateSettings { it.copy(fgsStatusText = fbStatus, backgroundServiceRunning = true) }
        }.onFailure { err ->
            val errMsg = "ОШИБКА FGS: ${err.javaClass.simpleName}"
            DsxRuntime.shizukuBridge.log("$errMsg: ${err.message}")
            DsxRuntime.updateSettings { it.copy(fgsStatusText = errMsg, backgroundServiceRunning = false) }
        }
    }

    /**
     * Universal Background Keep-Alive Guard:
     * Gently maintains active non-OFF triggers/RGB when DSX is minimized, while strictly
     * pausing whenever Audio-to-Haptics (0x31/0x32/0x36), BT Speaker, MP3 Player, Intercom,
     * Wave/HD demos, or Dynamic Game Engine are running so packets NEVER collide!
     */
    private fun ensureUniversalKeepAliveLoop() {
        if (keepAliveJob?.isActive == true) return
        keepAliveJob = serviceScope.launch {
            while (isActive) {
                delay(1200)
                val s = DsxRuntime.settings.value
                if (!s.backgroundKeepAliveEnabled) continue
                val gameState = GameProfileEngine.state.value
                if (gameState.activeGame != null) continue

                // Strictly pause during ANY active audio/haptics/speaker stream (including 0x32 & 0x31 Audio-to-Haptics!)
                val streamBusy = s.audioHapticsEnabled ||
                    BluetoothSpeaker0x36Engine.activeTest.value != null ||
                    BluetoothAudioHub.state.value.filePlaying ||
                    BluetoothAudioHub.state.value.intercomActive ||
                    BluetoothAudioHub.state.value.activeSoundEffect != null ||
                    WaveHaptics0x32Engine.playingDemo.value != null ||
                    HdHapticsEngine.playingPattern.value != null
                if (streamBusy) continue

                DsxRuntime.sendBackgroundKeepAliveFrame()
            }
        }
    }

    private fun ensureLightAnimationLoop() {
        if (lightJob?.isActive == true) return
        lightJob = serviceScope.launch {
            var phase = 0f
            while (isActive) {
                val s = DsxRuntime.settings.value
                val dev = DsxRuntime.controllerManager.deviceInfo.value
                val gameActive = GameProfileEngine.state.value.activeGame != null
                val audioStreamBusy = s.audioHapticsEnabled &&
                    (s.btSpeakerStreamEnabled || s.hapticDriverMode == HapticDriverMode.PS5_WAVE_0X32)

                if ((dev.isConnected || dev.bluetoothDevice != null) && !gameActive && !audioStreamBusy) {
                    when (s.lightbarAnimation) {
                        LightbarAnimationMode.STATIC -> {
                            delay(500)
                        }

                        LightbarAnimationMode.RAINBOW -> {
                            phase = (phase + 4f) % 360f
                            val rgb = Color.HSVToColor(floatArrayOf(phase, 1f, 1f))
                            DsxRuntime.applyLightbarColor(
                                Color.red(rgb),
                                Color.green(rgb),
                                Color.blue(rgb),
                                silent = true
                            )
                            delay(65)
                        }

                        LightbarAnimationMode.BREATHING -> {
                            phase = (phase + 0.11f) % (2f * Math.PI.toFloat())
                            val factor = 0.12f + 0.88f * ((sin(phase) + 1f) * 0.5f)
                            DsxRuntime.applyLightbarColor(
                                (s.lightbarRed * factor).toInt(),
                                (s.lightbarGreen * factor).toInt(),
                                (s.lightbarBlue * factor).toInt(),
                                silent = true
                            )
                            delay(65)
                        }

                        LightbarAnimationMode.BATTERY -> {
                            val pct = dev.batteryPercent ?: 100
                            val (r, g, b) = when {
                                pct > 60 -> Triple(0, 230, 80)
                                pct > 25 -> Triple(255, 190, 0)
                                else -> {
                                    phase = (phase + 0.25f) % (2f * Math.PI.toFloat())
                                    val pulse = if (sin(phase) > 0) 255 else 30
                                    Triple(pulse, 0, 0)
                                }
                            }
                            DsxRuntime.applyLightbarColor(r, g, b, silent = true)
                            delay(180)
                        }
                    }
                } else {
                    delay(500)
                }
            }
        }
    }

    private fun obtainOrReuseProjection(resultCode: Int, data: Intent): MediaProjection? {
        mediaProjection?.let { return it }
        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = runCatching {
            projectionManager.getMediaProjection(resultCode, data)
        }.onFailure {
            DsxRuntime.shizukuBridge.log("Ошибка MediaProjection: ${it.message}")
        }.getOrNull() ?: return null

        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                DsxRuntime.shizukuBridge.log("MediaProjection остановлен системой")
                stopHudVisionCapture(releaseProjectionIfUnused = false)
                stopAudioCapture(releaseProjectionIfUnused = true, updateForegroundType = true)
            }
        }
        runCatching { projection.registerCallback(callback, mainHandler) }
            .onFailure { DsxRuntime.shizukuBridge.log("Ошибка registerCallback: ${it.message}") }

        mediaProjection = projection
        mediaProjectionCallback = callback
        mediaProjectionActive = true
        return projection
    }

    private fun releaseProjectionNow() {
        val proj = mediaProjection
        val cb = mediaProjectionCallback
        mediaProjection = null
        mediaProjectionCallback = null
        mediaProjectionActive = false
        if (proj != null) {
            if (cb != null) runCatching { proj.unregisterCallback(cb) }
            runCatching { proj.stop() }
        }
    }

    private fun startHudVisionCapture(resultCode: Int, data: Intent) {
        val projection = obtainOrReuseProjection(resultCode, data)
        if (projection == null) {
            if (audioJob?.isActive != true) mediaProjectionActive = false
            GameProfileEngine.setHudVisionActive(false, "Ошибка MediaProjection")
            return
        }
        startHudVisionLoopWithProjection(projection)
    }

    private fun getLiveDisplaySize(): Pair<Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val bounds = wm.maximumWindowMetrics.bounds
        var w = bounds.width().coerceAtLeast(320)
        var h = bounds.height().coerceAtLeast(320)
        val dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val rot = dm.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val isRotatedLandscape = (rot == Surface.ROTATION_90 || rot == Surface.ROTATION_270)
        if (isRotatedLandscape && w < h) {
            val tmp = w; w = h; h = tmp
        } else if (!isRotatedLandscape && w > h) {
            // Keep natural landscape devices as-is; phones in ROTATION_0 are portrait
            val natPortrait = resources.displayMetrics.widthPixels < resources.displayMetrics.heightPixels
            if (natPortrait) { val tmp = w; w = h; h = tmp }
        }
        return w to h
    }

    /**
     * Gamepad-safe MediaProjection HUD Vision (4 FPS, tiny ~480x216 RGBA_8888 VirtualDisplay):
     * Creates VirtualDisplay IMMEDIATELY so Android 14/15/16 never invalidates the projection token,
     * tracks REAL live screen rotation via WindowManager + DisplayManager (NOT stale Service resources!),
     * and resizes seamlessly when Tomb Raider enters landscape!
     */
    private fun startHudVisionLoopWithProjection(projection: MediaProjection) {
        stopHudVisionCapture(releaseProjectionIfUnused = false)
        hudVisionRunning = true
        GameProfileEngine.setHudVisionActive(true, "HUD Vision ✓ (ожидание игры)")
        DsxRuntime.shizukuBridge.log("Tomb Raider HUD Vision запущен (MediaProjection, безопасно для геймпада)")

        hudVisionJob = serviceScope.launch(Dispatchers.Default) {
            val densityDpi = resources.displayMetrics.densityDpi.coerceAtLeast(160)
            val (initW, initH) = getLiveDisplaySize()
            var curW = if (initW >= initH) {
                ((216f * initW / initH).toInt() and 0xFFFE).coerceIn(320, 640)
            } else {
                216
            }
            var curH = if (initW >= initH) {
                216
            } else {
                ((216f * initH / initW).toInt() and 0xFFFE).coerceIn(320, 640)
            }

            // CRITICAL FOR ANDROID 14-16: Create VirtualDisplay IMMEDIATELY while token is fresh!
            try {
                val initReader = ImageReader.newInstance(curW, curH, PixelFormat.RGBA_8888, 2)
                hudImageReader = initReader
                hudVirtualDisplay = projection.createVirtualDisplay(
                    "DSX_HUD_Vision",
                    curW,
                    curH,
                    densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    initReader.surface,
                    null,
                    mainHandler
                )
            } catch (e: Exception) {
                DsxRuntime.shizukuBridge.log("Ошибка createVirtualDisplay: ${e.javaClass.simpleName}: ${e.message}")
                GameProfileEngine.setHudVisionActive(false, "Ошибка VirtualDisplay")
                hudVisionRunning = false
                return@launch
            }

            var landscapeFrames = 0
            try {
                while (isActive && hudVisionRunning) {
                    delay(240)
                    val st = GameProfileEngine.state.value
                    if (st.activeGame?.id != "tomb_raider_2013") continue

                    val (screenW, screenH) = getLiveDisplaySize()
                    if (screenW <= screenH) continue // wait until Tomb Raider is in landscape!

                    val targetH = 216
                    val targetW = ((targetH.toFloat() * screenW / screenH).toInt() and 0xFFFE).coerceIn(320, 640)

                    if (curW != targetW || curH != targetH) {
                        val oldReader = hudImageReader
                        val newReader = ImageReader.newInstance(targetW, targetH, PixelFormat.RGBA_8888, 2)
                        hudVirtualDisplay?.resize(targetW, targetH, densityDpi)
                        hudVirtualDisplay?.surface = newReader.surface
                        hudImageReader = newReader
                        runCatching { oldReader?.close() }
                        curW = targetW
                        curH = targetH
                        DsxRuntime.shizukuBridge.log("HUD Vision переключён в альбомный режим (${curW}x${curH})")
                        delay(120)
                        continue
                    }

                    val image = runCatching { hudImageReader?.acquireLatestImage() }.getOrNull() ?: continue
                    try {
                        landscapeFrames++
                        if (landscapeFrames == 1) {
                            DsxRuntime.shizukuBridge.log("HUD Vision получает кадры Tomb Raider (${image.width}x${image.height}) ✓")
                        }
                        if (landscapeFrames == 1 || landscapeFrames % 12 == 0) {
                            GameProfileEngine.setHudVisionActive(true, "HUD Vision ✓ #${landscapeFrames}")
                        }
                        val plane = image.planes[0]
                        val detected = TombRaiderHudDetector.detectWeaponIdFromRgba(
                            buffer = plane.buffer,
                            width = image.width,
                            height = image.height,
                            pixelStride = plane.pixelStride,
                            rowStride = plane.rowStride
                        )
                        if (detected != null) {
                            GameProfileEngine.onHudDetectedWeapon(detected)
                        }
                    } finally {
                        runCatching { image.close() }
                    }
                }
            } catch (e: Exception) {
                DsxRuntime.shizukuBridge.log("HUD Vision остановлен: ${e.message}")
            } finally {
                hudVisionRunning = false
                runCatching { hudVirtualDisplay?.release() }
                hudVirtualDisplay = null
                runCatching { hudImageReader?.close() }
                hudImageReader = null
                GameProfileEngine.setHudVisionActive(false, "Выкл")
            }
        }
    }

    private fun stopHudVisionCapture(releaseProjectionIfUnused: Boolean = false) {
        hudVisionRunning = false
        hudVisionJob?.cancel()
        hudVisionJob = null
        runCatching { hudVirtualDisplay?.release() }
        hudVirtualDisplay = null
        runCatching { hudImageReader?.close() }
        hudImageReader = null
        GameProfileEngine.setHudVisionActive(false, "Выкл")
        if (releaseProjectionIfUnused && audioJob?.isActive != true) {
            releaseProjectionNow()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioCapture(resultCode: Int, data: Intent) {
        stopAudioCapture(releaseProjectionIfUnused = false, updateForegroundType = false)

        val projection = obtainOrReuseProjection(resultCode, data)
        if (projection == null) {
            if (!hudVisionRunning) mediaProjectionActive = false
            return
        }

        DsxRuntime.updateSettings { it.copy(audioHapticsEnabled = true) }
        DsxRuntime.shizukuBridge.log("Audio-to-Haptics / BT Speaker 0x36 запущен (48 kHz Stereo DSP)")

        audioJob = serviceScope.launch(Dispatchers.IO) {
            val sampleRate = 48000
            val config = runCatching {
                AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .build()
            }.onFailure {
                DsxRuntime.shizukuBridge.log("Ошибка AudioPlaybackCaptureConfig: ${it.message}")
            }.getOrNull() ?: return@launch

            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                .build()

            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val recorder = runCatching {
                AudioRecord.Builder()
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(minBuf * 2)
                    .setAudioPlaybackCaptureConfig(config)
                    .build()
            }.onFailure {
                DsxRuntime.shizukuBridge.log("Ошибка AudioRecord: ${it.message}")
            }.getOrNull() ?: return@launch

            val buffer = ShortArray(512 * 2)
            val bassAlpha = 0.018f
            var lpStateL = 0f
            var lpStateR = 0f
            var prevHighRms = 0f
            var lastSentZero = true
            var btSpeakerInited = false
            var bt32Inited = false
            var first0x36Logged = false
            var frameTick = 0

            try {
                recorder.startRecording()
                while (isActive) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read < 64) continue
                    val stereoFrames = read / 2

                    var bassEnergy = 0.0
                    var highEnergy = 0.0
                    for (f in 0 until stereoFrames) {
                        val sL = buffer[f * 2] / 32768f
                        val sR = buffer[f * 2 + 1] / 32768f
                        lpStateL += bassAlpha * (sL - lpStateL)
                        lpStateR += bassAlpha * (sR - lpStateR)
                        val mono = (sL + sR) * 0.5f
                        val lpMono = (lpStateL + lpStateR) * 0.5f
                        val high = mono - lpMono
                        bassEnergy += (lpMono * lpMono)
                        highEnergy += (high * high)
                    }

                    val bassRms = sqrt(bassEnergy / stereoFrames).toFloat()
                    val highRms = sqrt(highEnergy / stereoFrames).toFloat()
                    val transientDelta = (highRms - prevHighRms).coerceAtLeast(0f)
                    prevHighRms = prevHighRms * 0.65f + highRms * 0.35f

                    val s = DsxRuntime.settings.value
                    val preset = s.audioHapticPreset
                    val sens = s.audioSensitivity
                    val gate = s.audioThreshold

                    val rawBass = bassRms * sens * preset.bassGain
                    val rawHigh = (highRms * preset.highGain + transientDelta * preset.transientBoost * 3.0f) * sens
                    val normBass = (rawBass - gate).coerceAtLeast(0f).coerceIn(0f, 1f)
                    val normHigh = (rawHigh - gate).coerceAtLeast(0f).coerceIn(0f, 1f)
                    DsxRuntime.updateAudioMeter(normBass, normHigh)

                    val leftMotor = (normBass * 255f).toInt().coerceIn(0, 255)
                    val rightMotor = (normHigh * 255f).toInt().coerceIn(0, 255)

                    val wave64 = ByteArray(64)
                    val master = s.hdMasterStrength.coerceIn(0.2f, 1f)
                    val step = (stereoFrames / 32).coerceAtLeast(1)
                    for (k in 0 until 32) {
                        var accL = 0f
                        var accR = 0f
                        val base = k * step
                        for (j in 0 until step) {
                            val idx = (base + j).coerceAtMost(stereoFrames - 1)
                            accL += buffer[idx * 2] / 32768f
                            accR += buffer[idx * 2 + 1] / 32768f
                        }
                        val avgL = (accL / step) * sens * 2.4f * master
                        val avgR = (accR / step) * sens * 2.4f * master
                        wave64[k * 2] = (avgL * 124f).toInt().coerceIn(-127, 127).toByte()
                        wave64[k * 2 + 1] = (avgR * 124f).toInt().coerceIn(-127, 127).toByte()
                    }

                    if (s.btSpeakerStreamEnabled) {
                        if (!btSpeakerInited) {
                            BluetoothSpeaker0x36Engine.sendSpeakerSetup0x31()
                            btSpeakerInited = true
                            delay(25)
                        }
                        val gain = s.btSpeakerSoftwareGain.coerceIn(0.3f, 2.5f)
                        val gainedBuffer = if (gain != 1.0f) {
                            ShortArray(buffer.size) { idx ->
                                (buffer[idx] * gain).toInt()
                                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                            }
                        } else {
                            buffer
                        }
                        val hapticsPayload = if (s.btSpeakerWithHaptics) wave64 else ByteArray(64)
                        BluetoothSpeaker0x36Engine.sendLive512StereoFrame(
                            pcm512Stereo = gainedBuffer,
                            haptics64Bytes = hapticsPayload,
                            logFirstPacket = !first0x36Logged
                        )
                        first0x36Logged = true
                    } else if (s.hapticDriverMode == HapticDriverMode.PS5_WAVE_0X32) {
                        if (!bt32Inited) {
                            WaveHaptics0x32Engine.ensureAudioHaptics0x32Init(force = true)
                            bt32Inited = true
                            delay(20)
                        }
                        if (leftMotor > 4 || rightMotor > 4) {
                            WaveHaptics0x32Engine.send3kHzStereoFrame(wave64)
                            lastSentZero = false
                        } else if (!lastSentZero) {
                            WaveHaptics0x32Engine.send3kHzStereoFrame(ByteArray(64))
                            lastSentZero = true
                        }
                    } else {
                        frameTick++
                        if (frameTick % 2 == 0) {
                            if (leftMotor > 6 || rightMotor > 6) {
                                DsxRuntime.sendHdRumbleFrame(leftMotor, rightMotor)
                                lastSentZero = false
                            } else if (!lastSentZero) {
                                DsxRuntime.sendHdRumbleFrame(0, 0)
                                lastSentZero = true
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                DsxRuntime.shizukuBridge.log("Audio-to-Haptics остановлен: ${e.message}")
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                BluetoothSpeaker0x36Engine.resetLiveEncoder()
                DsxRuntime.sendHdRumbleFrame(0, 0)
                DsxRuntime.updateAudioMeter(0f, 0f)
            }
        }
    }

    private fun stopAudioCapture(releaseProjectionIfUnused: Boolean = true, updateForegroundType: Boolean = false) {
        audioJob?.cancel()
        audioJob = null
        if (releaseProjectionIfUnused && !hudVisionRunning) {
            releaseProjectionNow()
        }
        DsxRuntime.controllerManager.stopRumble()
        DsxRuntime.updateAudioMeter(0f, 0f)
        DsxRuntime.updateSettings { it.copy(audioHapticsEnabled = false) }
        if (updateForegroundType && isServiceRunning) {
            promoteForeground(subtitle = buildCurrentSubtitle())
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "DSX Android Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Фоновое управление DualSense (курки, RGB, динамик и игровые профили)"
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(subtitle: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DsxForegroundService::class.java).apply { action = ACTION_STOP_ALL },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("DSX Android активен")
            .setContentText(subtitle)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Стоп", stopIntent)
            .build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        DsxRuntime.shizukuBridge.log("Задача DSX смахнута из недавних — FGS продолжает работу")
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isServiceRunning = false
        stopHudVisionCapture(releaseProjectionIfUnused = false)
        stopAudioCapture(releaseProjectionIfUnused = true, updateForegroundType = false)
        intercomActive = false
        lightJob?.cancel()
        keepAliveJob?.cancel()
        releaseCpuWakeLock()
        serviceScope.cancel()
        DsxRuntime.updateSettings {
            it.copy(backgroundServiceRunning = false, fgsStatusText = "Выключен")
        }
        DsxRuntime.shizukuBridge.log("FGS уничтожен системой")
        super.onDestroy()
    }
}
