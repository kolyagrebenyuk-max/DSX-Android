package com.dsx.android.controller

import com.dsx.android.data.DsxRuntime
import com.dsx.android.protocol.AudioOutputRoute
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
import io.github.jaredmdobson.concentus.OpusApplication
import io.github.jaredmdobson.concentus.OpusEncoder
import kotlin.math.PI
import kotlin.math.sin

enum class BtSpeakerTestMode(val titleRu: String) {
    PS5_CHIME("Мелодия PS5 (BT 0x36)"),
    TONE_800HZ("Тон 800 Гц (BT 0x36)")
}

/**
 * Streams real Opus-encoded audio directly to the DualSense built-in speaker (or 3.5mm jack)
 * over Bluetooth HID Report 0x36 (398 bytes, sub-packet 0x13 = 200B Opus 48kHz stereo 10ms CBR 160kbps),
 * while simultaneously supporting synchronized 3 kHz HD Haptics in sub-packet 0x12!
 *
 * Verified byte-for-byte against GeorgLegato/LinuxAudio4Dualsense5 (ps5bt_membrane.py) & DS5_Bridge.
 */
object BluetoothSpeaker0x36Engine {

    private const val OPUS_SAMPLE_RATE = 48000
    private const val OPUS_CHANNELS = 2
    private const val OPUS_FRAME_SAMPLES = 480      // 10 ms @ 48 kHz
    private const val INPUT_BLOCK_FRAMES = 512      // exact DualSense clock block: 512 / 48000 = 10.667 ms
    private const val OPUS_BITRATE_CBR = 160000     // 200 bytes/frame @ 10 ms CBR
    private const val PACKET_INTERVAL_NS = 10_666_667L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var testJob: Job? = null

    private val _activeTest = MutableStateFlow<BtSpeakerTestMode?>(null)
    val activeTest: StateFlow<BtSpeakerTestMode?> = _activeTest.asStateFlow()

    // Precomputed linear resample table: 512 input stereo frames -> 480 Opus stereo frames
    private val resampleIdx = IntArray(OPUS_FRAME_SAMPLES)
    private val resampleNext = IntArray(OPUS_FRAME_SAMPLES)
    private val resampleFrac = FloatArray(OPUS_FRAME_SAMPLES)

    init {
        val step = (INPUT_BLOCK_FRAMES - 1).toFloat() / (OPUS_FRAME_SAMPLES - 1).toFloat()
        for (i in 0 until OPUS_FRAME_SAMPLES) {
            val src = i * step
            val idx = src.toInt()
            val nxt = if (idx < INPUT_BLOCK_FRAMES - 1) idx + 1 else idx
            resampleIdx[i] = idx
            resampleNext[i] = nxt
            resampleFrac[i] = src - idx
        }
    }

    @Volatile
    private var liveEncoder: OpusEncoder? = null
    private val liveOpusOut = ByteArray(256)
    private val liveResampled = ShortArray(OPUS_FRAME_SAMPLES * 2)

    private fun createDualSenseOpusEncoder(): OpusEncoder {
        return OpusEncoder(OPUS_SAMPLE_RATE, OPUS_CHANNELS, OpusApplication.OPUS_APPLICATION_AUDIO).apply {
            bitrate = OPUS_BITRATE_CBR
            useVBR = false
            complexity = 0
        }
    }

    fun sendSpeakerSetup0x31(): Boolean {
        val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice ?: return false
        val s = DsxRuntime.settings.value
        val route = if (s.btSpeakerUseHeadsetJack) AudioOutputRoute.HEADPHONES else AudioOutputRoute.SPEAKER
        val setup = DualSenseProtocol.buildBluetoothSpeakerSetupReport(
            speakerVolume = s.speakerVolume.coerceIn(0x20, 0xFF),
            preampGain = s.speakerPreampGain.coerceIn(0, 7),
            route = route
        )
        val res = DsxRuntime.shizukuBridge.sendRawBluetoothPacket(
            device = dev,
            packet = setup,
            transport = s.transportMode,
            silent = false
        ) { "$it [0x31 SPEAKER SETUP route=${route.name}]" }
        return res.isSuccess
    }

    /**
     * Encodes 512 stereo int16 frames (48 kHz) into a 200-byte CBR Opus frame and sends
     * a 398-byte Report 0x36 (with optional synchronized 3 kHz HD Haptics in sub-packet 0x12).
     */
    fun sendLive512StereoFrame(
        pcm512Stereo: ShortArray,
        haptics64Bytes: ByteArray = ByteArray(64),
        logFirstPacket: Boolean = false
    ): Boolean {
        val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice ?: return false
        val encoder = liveEncoder ?: createDualSenseOpusEncoder().also { liveEncoder = it }

        // Resample 512 stereo frames -> 480 Opus stereo frames
        for (i in 0 until OPUS_FRAME_SAMPLES) {
            val b = resampleIdx[i] shl 1
            val n = resampleNext[i] shl 1
            val f = resampleFrac[i]
            val o = i shl 1
            val l0 = pcm512Stereo[b].toInt()
            val r0 = pcm512Stereo[b + 1].toInt()
            liveResampled[o] = (l0 + ((pcm512Stereo[n].toInt() - l0) * f).toInt()).toShort()
            liveResampled[o + 1] = (r0 + ((pcm512Stereo[n + 1].toInt() - r0) * f).toInt()).toShort()
        }

        val encodedLen = runCatching {
            encoder.encode(liveResampled, 0, OPUS_FRAME_SAMPLES, liveOpusOut, 0, 200)
        }.getOrDefault(0)
        if (encodedLen <= 0) return false

        val opus200 = ByteArray(200)
        System.arraycopy(liveOpusOut, 0, opus200, 0, minOf(encodedLen, 200))

        val s = DsxRuntime.settings.value
        val useHeadset = s.btSpeakerUseHeadsetJack

        val pkt = DualSenseProtocol.buildBluetoothSpeaker0x36Report(
            opus200Bytes = opus200,
            haptics64Bytes = haptics64Bytes,
            useHeadsetJack = useHeadset,
            speakerVolume = s.speakerVolume.coerceIn(0x20, 0xFF),
            lightbarRed = s.lightbarRed,
            lightbarGreen = s.lightbarGreen,
            lightbarBlue = s.lightbarBlue
        )

        return DsxRuntime.shizukuBridge.sendRawBluetoothPacket(
            device = dev,
            packet = pkt,
            transport = s.transportMode,
            silent = !logFirstPacket
        ) { "$it [0x36 OPUS len=$encodedLen]" }.isSuccess
    }

    fun resetLiveEncoder() {
        liveEncoder = null
    }

    /**
     * Synthesizes a crystal-clear PlayStation chime or 800 Hz test tone directly to the DualSense
     * internal membrane speaker over Bluetooth (Report 0x36 + Concentus Opus CBR 160kbps)!
     */
    fun playBluetoothSpeakerTest(mode: BtSpeakerTestMode) {
        stopTest()
        WaveHaptics0x32Engine.stopDemo()
        HdHapticsEngine.stopPattern()
        _activeTest.value = mode
        DsxRuntime.shizukuBridge.log("Запуск BT-динамика (Opus 0x36): ${mode.titleRu}")

        testJob = scope.launch {
            sendSpeakerSetup0x31()
            delay(40)

            val encoder = runCatching { createDualSenseOpusEncoder() }.onFailure {
                DsxRuntime.shizukuBridge.log("Ошибка OpusEncoder: ${it.message}")
            }.getOrNull() ?: run {
                _activeTest.value = null
                return@launch
            }

            val totalPackets = 150 // ~1.6 seconds
            val pcm480 = ShortArray(OPUS_FRAME_SAMPLES * 2)
            val opusOut = ByteArray(256)
            val haptics64 = ByteArray(64)
            var sampleIdx = 0L
            var nextDeadlineNs = System.nanoTime()

            try {
                for (pktIdx in 0 until totalPackets) {
                    if (!isActive) break

                    for (i in 0 until OPUS_FRAME_SAMPLES) {
                        val t = sampleIdx.toDouble() / OPUS_SAMPLE_RATE
                        val progress = pktIdx.toFloat() / totalPackets.toFloat()
                        val fadeIn = (sampleIdx / 1920.0).coerceIn(0.0, 1.0)
                        val fadeOut = ((totalPackets - pktIdx) / 15.0).coerceIn(0.0, 1.0)

                        val wave = when (mode) {
                            BtSpeakerTestMode.PS5_CHIME -> {
                                val f = when {
                                    progress < 0.30f -> 523.25 // C5
                                    progress < 0.60f -> 659.25 // E5
                                    else -> 783.99             // G5
                                }
                                (sin(2.0 * PI * f * t) * 0.65 + sin(2.0 * PI * (f * 2.0) * t) * 0.15)
                            }
                            BtSpeakerTestMode.TONE_800HZ -> {
                                sin(2.0 * PI * 800.0 * t) * 0.72
                            }
                        }

                        val sample = (wave * fadeIn * fadeOut * Short.MAX_VALUE).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        pcm480[i * 2] = sample
                        pcm480[i * 2 + 1] = sample
                        sampleIdx++
                    }

                    val encLen = encoder.encode(pcm480, 0, OPUS_FRAME_SAMPLES, opusOut, 0, 200)
                    val opus200 = ByteArray(200)
                    if (encLen > 0) {
                        System.arraycopy(opusOut, 0, opus200, 0, minOf(encLen, 200))
                    }

                    val s = DsxRuntime.settings.value
                    val useHeadset = s.btSpeakerUseHeadsetJack

                    val pkt = DualSenseProtocol.buildBluetoothSpeaker0x36Report(
                        opus200Bytes = opus200,
                        haptics64Bytes = haptics64,
                        useHeadsetJack = useHeadset,
                        speakerVolume = s.speakerVolume.coerceIn(0x20, 0xFF),
                        lightbarRed = s.lightbarRed,
                        lightbarGreen = s.lightbarGreen,
                        lightbarBlue = s.lightbarBlue
                    )

                    val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice
                    if (dev != null) {
                        val res = DsxRuntime.shizukuBridge.sendRawBluetoothPacket(
                            device = dev,
                            packet = pkt,
                            transport = s.transportMode,
                            silent = pktIdx > 0
                        ) { "$it [0x36 SPEAKER OPUS=${encLen}B]" }
                        if (pktIdx == 0 && res.isFailure) {
                            break
                        }
                    }

                    nextDeadlineNs += PACKET_INTERVAL_NS
                    val waitMs = (nextDeadlineNs - System.nanoTime()) / 1_000_000L
                    if (waitMs > 0) delay(waitMs) else nextDeadlineNs = System.nanoTime()
                }
            } finally {
                // Flush 12 silence Opus frames so controller doesn't repeat the tail buffer
                val silencePcm = ShortArray(OPUS_FRAME_SAMPLES * 2)
                val encLen = runCatching { encoder.encode(silencePcm, 0, OPUS_FRAME_SAMPLES, opusOut, 0, 200) }.getOrDefault(0)
                val silenceOpus = ByteArray(200)
                if (encLen > 0) System.arraycopy(opusOut, 0, silenceOpus, 0, minOf(encLen, 200))
                val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice
                if (dev != null) {
                    repeat(10) {
                        val pkt = DualSenseProtocol.buildBluetoothSpeaker0x36Report(silenceOpus)
                        DsxRuntime.shizukuBridge.sendRawBluetoothPacket(dev, pkt, DsxRuntime.settings.value.transportMode, silent = true)
                        delay(10)
                    }
                }
                _activeTest.value = null
            }
        }
    }

    fun stopTest() {
        testJob?.cancel()
        testJob = null
        _activeTest.value = null
    }
}
