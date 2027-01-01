package com.dsx.android.controller

import com.dsx.android.data.DsxRuntime
import com.dsx.android.protocol.DualSenseProtocol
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
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

enum class Wave0x32Demo(val titleRu: String, val descRu: String) {
    PS5_CHORD("PS5 Мелодия (0x32)", "Актуаторы играют 3-нотный аккорд 3 кГц"),
    PURE_SINE("Синусоида 160 Гц", "Бархатная чистая звуковая волна"),
    STEREO_PAN("Стерео-перекат L↔R", "Волна перетекает из левой ручки в правую"),
    SAND_TEXTURE("Текстура песка", "Высокочастотное шуршание (3 кГц)")
}

/**
 * Streams true 3 kHz 8-bit signed stereo audio waveforms to DualSense HD voice-coil actuators
 * over Bluetooth HID Report 0x32 (142 bytes, 32 stereo frames per ~10.67 ms packet).
 * Fixed with verified 0x32 + 0x90/0x3F init report and byte[9] = 0xFF!
 */
object WaveHaptics0x32Engine {

    private const val SAMPLE_RATE_3KHZ = 3000.0
    private const val FRAMES_PER_PACKET = 32
    private const val PACKET_INTERVAL_NS = 10_666_667L // exact 32 / 3000 s = 10.667 ms

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var demoJob: Job? = null

    private val _playingDemo = MutableStateFlow<Wave0x32Demo?>(null)
    val playingDemo: StateFlow<Wave0x32Demo?> = _playingDemo.asStateFlow()

    @Volatile
    private var initialized0x32 = false

    fun ensureAudioHaptics0x32Init(force: Boolean = false): Boolean {
        if (initialized0x32 && !force) return true
        val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice ?: return false
        val s = DsxRuntime.settings.value
        val initPacket = DualSenseProtocol.buildBluetoothHaptics0x32InitReport(
            r = s.lightbarRed,
            g = s.lightbarGreen,
            b = s.lightbarBlue
        )
        val res = DsxRuntime.shizukuBridge.sendRawBluetoothPacket(
            device = dev,
            packet = initPacket,
            transport = s.transportMode,
            silent = false
        ) { "$it [0x32 INIT 0x90/0x3F]" }
        initialized0x32 = res.isSuccess
        return initialized0x32
    }

    fun resetInit() {
        initialized0x32 = false
    }

    fun send3kHzStereoFrame(pcm64Bytes: ByteArray): Boolean {
        val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice ?: return false
        if (!initialized0x32) {
            ensureAudioHaptics0x32Init(force = true)
        }
        val packet = DualSenseProtocol.buildBluetoothHaptics0x32Report(pcm64Bytes)
        return DsxRuntime.shizukuBridge.sendRawBluetoothPacket(
            device = dev,
            packet = packet,
            transport = DsxRuntime.settings.value.transportMode,
            silent = true
        ).isSuccess
    }

    fun playDemo(demo: Wave0x32Demo) {
        stopDemo()
        HdHapticsEngine.stopPattern()
        BluetoothSpeaker0x36Engine.stopTest()
        _playingDemo.value = demo
        DsxRuntime.shizukuBridge.log("Запуск 3кГц волны 0x32 (fixed 0xFF): ${demo.titleRu}")

        demoJob = scope.launch {
            ensureAudioHaptics0x32Init(force = true)
            delay(25)

            val totalPackets = 175 // ~1.86 seconds
            val pcm = ByteArray(FRAMES_PER_PACKET * 2)
            var sampleIndex = 0L
            val master = DsxRuntime.settings.value.hdMasterStrength.coerceIn(0.25f, 1f)
            var nextDeadlineNs = System.nanoTime()

            try {
                for (pkt in 0 until totalPackets) {
                    if (!isActive) break

                    for (f in 0 until FRAMES_PER_PACKET) {
                        val t = sampleIndex / SAMPLE_RATE_3KHZ
                        val progress = pkt.toFloat() / totalPackets.toFloat()
                        val (lVal, rVal) = when (demo) {
                            Wave0x32Demo.PS5_CHORD -> {
                                val freq = when {
                                    progress < 0.33f -> 220.0
                                    progress < 0.66f -> 277.18
                                    else -> 329.63
                                }
                                val v = sin(2.0 * PI * freq * t) * 0.92
                                v to v
                            }

                            Wave0x32Demo.PURE_SINE -> {
                                val env = sin(progress * PI)
                                val v = sin(2.0 * PI * 155.0 * t) * env * 0.96
                                v to v
                            }

                            Wave0x32Demo.STEREO_PAN -> {
                                val pan = (sin(2.0 * PI * 1.3 * t) + 1.0) * 0.5
                                val carrier = sin(2.0 * PI * 130.0 * t) * 0.96
                                (carrier * (1.0 - pan)) to (carrier * pan)
                            }

                            Wave0x32Demo.SAND_TEXTURE -> {
                                val grainL = (Random.nextDouble() * 2.0 - 1.0) * 0.70 * sin(2.0 * PI * 5.0 * t)
                                val grainR = (Random.nextDouble() * 2.0 - 1.0) * 0.70 * sin(2.0 * PI * 5.0 * t + 1.3)
                                grainL to grainR
                            }
                        }

                        pcm[f * 2] = (lVal * 124.0 * master).toInt().coerceIn(-127, 127).toByte()
                        pcm[f * 2 + 1] = (rVal * 124.0 * master).toInt().coerceIn(-127, 127).toByte()
                        sampleIndex++
                    }

                    val packet = DualSenseProtocol.buildBluetoothHaptics0x32Report(pcm)
                    val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice
                    if (dev != null) {
                        val res = DsxRuntime.shizukuBridge.sendRawBluetoothPacket(
                            device = dev,
                            packet = packet,
                            transport = DsxRuntime.settings.value.transportMode,
                            silent = pkt > 0
                        ) { "$it [0x32 DATA]" }
                        if (pkt == 0 && res.isFailure) {
                            break
                        }
                    }

                    nextDeadlineNs += PACKET_INTERVAL_NS
                    val waitMs = (nextDeadlineNs - System.nanoTime()) / 1_000_000L
                    if (waitMs > 0) {
                        delay(waitMs)
                    } else {
                        nextDeadlineNs = System.nanoTime()
                    }
                }
            } finally {
                // Flush 8 silence packets so firmware doesn't loop the last buffer!
                val silence = ByteArray(64)
                repeat(8) {
                    send3kHzStereoFrame(silence)
                    delay(10)
                }
                _playingDemo.value = null
            }
        }
    }

    fun stopDemo() {
        demoJob?.cancel()
        demoJob = null
        _playingDemo.value = null
    }
}
