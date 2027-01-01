package com.dsx.android.service

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.dsx.android.MainActivity
import com.dsx.android.controller.BluetoothAudioHub
import com.dsx.android.controller.BluetoothSpeaker0x36Engine
import com.dsx.android.controller.HapticDriverMode
import com.dsx.android.controller.HdHapticsEngine
import com.dsx.android.controller.WaveHaptics0x32Engine
import com.dsx.android.data.DsxRuntime
import com.dsx.android.data.LightbarAnimationMode
import com.dsx.android.game.GameProfileEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class DsxForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "dsx_android_service"
        private const val NOTIFICATION_ID = 4201

        const val ACTION_START_BACKGROUND = "com.dsx.android.action.START_BACKGROUND"
        const val ACTION_START_AUDIO_HAPTICS = "com.dsx.android.action.START_AUDIO_HAPTICS"
        const val ACTION_STOP_AUDIO_HAPTICS = "com.dsx.android.action.STOP_AUDIO_HAPTICS"
        const val ACTION_STOP_ALL = "com.dsx.android.action.STOP_ALL"

        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        fun startBackground(context: Context) {
            val intent = Intent(context, DsxForegroundService::class.java).apply {
                action = ACTION_START_BACKGROUND
            }
            context.startForegroundService(intent)
        }

        fun startAudioHaptics(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, DsxForegroundService::class.java).apply {
                action = ACTION_START_AUDIO_HAPTICS
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            context.startForegroundService(intent)
        }

        fun stopAudioHaptics(context: Context) {
            val intent = Intent(context, DsxForegroundService::class.java).apply {
                action = ACTION_STOP_AUDIO_HAPTICS
            }
            context.startService(intent)
        }

        fun stopAll(context: Context) {
            val intent = Intent(context, DsxForegroundService::class.java).apply {
                action = ACTION_STOP_ALL
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var lightJob: Job? = null
    private var keepAliveJob: Job? = null
    private var audioJob: Job? = null
    private var mediaProjection: MediaProjection? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        DsxRuntime.init(applicationContext)
        createNotificationChannel()
        acquireCpuWakeLock()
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
        when (intent?.action) {
            ACTION_START_AUDIO_HAPTICS -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                promoteForeground(withMediaProjection = true, subtitle = "Audio-to-Rumble и RGB активны")
                ensureLightAnimationLoop()
                ensureUniversalKeepAliveLoop()
                if (resultCode == Activity.RESULT_OK && resultData != null) {
                    startAudioCapture(resultCode, resultData)
                } else {
                    DsxRuntime.shizukuBridge.log("Audio-to-Rumble: не получено разрешение MediaProjection")
                }
            }

            ACTION_STOP_AUDIO_HAPTICS -> {
                stopAudioCapture()
                promoteForeground(withMediaProjection = false, subtitle = "Фоновое управление DualSense")
            }

            ACTION_STOP_ALL -> {
                stopAudioCapture()
                lightJob?.cancel()
                lightJob = null
                keepAliveJob?.cancel()
                keepAliveJob = null
                releaseCpuWakeLock()
                DsxRuntime.updateSettings {
                    it.copy(backgroundServiceRunning = false, audioHapticsEnabled = false)
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            else -> {
                promoteForeground(withMediaProjection = false, subtitle = "Защита профиля DualSense в фоне")
                ensureLightAnimationLoop()
                ensureUniversalKeepAliveLoop()
            }
        }

        DsxRuntime.updateSettings { it.copy(backgroundServiceRunning = true) }
        return START_STICKY
    }

    private fun promoteForeground(withMediaProjection: Boolean, subtitle: String) {
        val notification = buildNotification(subtitle)
        val type = if (withMediaProjection) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        }
        startForeground(NOTIFICATION_ID, notification, type)
    }

    /**
     * Universal Background Keep-Alive Guard:
     * Keeps your triggers, RGB, and Player LEDs rock-solid after minimizing DSX Android!
     * Automatically pauses whenever high-rate 0x32/0x36/game-recoil streams are active.
     */
    private fun ensureUniversalKeepAliveLoop() {
        if (keepAliveJob?.isActive == true) return
        keepAliveJob = serviceScope.launch {
            while (isActive) {
                delay(750)
                val s = DsxRuntime.settings.value
                if (!s.backgroundKeepAliveEnabled) continue
                val gameState = GameProfileEngine.state.value
                // GameProfileEngine has its own keep-alive when a dynamic game profile is active
                if (gameState.activeGame != null) continue
                // Don't interrupt active 0x36 BT speaker / 0x32 wave / HD pattern demos
                val btAudioBusy = s.btSpeakerStreamEnabled && s.audioHapticsEnabled
                val demoBusy = BluetoothSpeaker0x36Engine.activeTest.value != null ||
                    BluetoothAudioHub.state.value.filePlaying ||
                    BluetoothAudioHub.state.value.intercomActive ||
                    WaveHaptics0x32Engine.playingDemo.value != null ||
                    HdHapticsEngine.playingPattern.value != null
                if (btAudioBusy || demoBusy) continue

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
                if ((dev.isConnected || dev.bluetoothDevice != null) && !gameActive) {
                    when (s.lightbarAnimation) {
                        LightbarAnimationMode.STATIC -> {
                            delay(450)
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

    @SuppressLint("MissingPermission")
    private fun startAudioCapture(resultCode: Int, data: Intent) {
        stopAudioCapture()

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = runCatching {
            projectionManager.getMediaProjection(resultCode, data)
        }.onFailure {
            DsxRuntime.shizukuBridge.log("Ошибка MediaProjection: ${it.message}")
        }.getOrNull() ?: return

        mediaProjection = projection
        DsxRuntime.updateSettings { it.copy(audioHapticsEnabled = true) }
        DsxRuntime.shizukuBridge.log("Audio-to-Haptics / BT Speaker 0x36 запущен (48 kHz Stereo DSP)")

        audioJob = serviceScope.launch(Dispatchers.IO) {
            val sampleRate = 48000
            val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .build()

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

            // Exact DualSense audio clock block: 512 stereo frames @ 48 kHz = 10.667 ms!
            val buffer = ShortArray(512 * 2)
            // Single-pole low-pass filter alpha for ~140 Hz sub-bass isolation at 48000 Hz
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

                    // Build 64-byte 3 kHz stereo HD haptics chunk (512 frames / 16 = exact 32 frames @ 3000 Hz!)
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
                        // Throttle 0x31 rumble packets to every 2nd block (~47 Hz) for rock-solid BT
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

    private fun stopAudioCapture() {
        audioJob?.cancel()
        audioJob = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        DsxRuntime.controllerManager.stopRumble()
        DsxRuntime.updateAudioMeter(0f, 0f)
        DsxRuntime.updateSettings { it.copy(audioHapticsEnabled = false) }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "DSX Android Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Фоновое управление DualSense (RGB и Audio-to-Rumble)"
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
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Стоп", stopIntent)
            .build()
    }

    override fun onDestroy() {
        stopAudioCapture()
        lightJob?.cancel()
        keepAliveJob?.cancel()
        releaseCpuWakeLock()
        serviceScope.cancel()
        DsxRuntime.updateSettings { it.copy(backgroundServiceRunning = false) }
        super.onDestroy()
    }
}
