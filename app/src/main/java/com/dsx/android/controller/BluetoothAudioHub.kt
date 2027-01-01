package com.dsx.android.controller

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.net.Uri
import android.provider.OpenableColumns
import com.dsx.android.data.DsxRuntime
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
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class BtSoundEffect(val titleRu: String, val descRu: String, val durationPackets: Int) {
    TROPHY("Трофей PS5", "Хрустальный аккорд", 125),
    RELOAD("Затвор / Клик", "Механический щелчок + вибро", 55),
    SONAR("Сонар / Радар", "Чистый пинг эхолота", 95),
    LASER("Лазер / Бластер", "Выстрел-свип + отдача", 65),
    NOTIFY("Уведомление", "Мягкий двойной динь-дон", 90),
    SIREN("Тревога", "Пульсирующая сирена", 130)
}

enum class AstroSoundCue(val packets: Int) {
    BUTTON_POP(16),
    TRIGGER_SNAP(20),
    BOT_CLINK(14),
    STAGE_CLEAR(42),
    ASTRO_LAUNCH(95)
}

data class BtAudioHubState(
    val activeSoundEffect: BtSoundEffect? = null,
    val intercomActive: Boolean = false,
    val intercomLevel: Float = 0f,
    val filePlaying: Boolean = false,
    val fileName: String? = null,
    val fileLevel: Float = 0f
)

/**
 * Full Bluetooth Audio Hub for DualSense Speaker (0x13) & 3.5mm Headset Jack (0x16) via Report 0x36 Opus:
 *  - 6 synthesized PS5 Soundboard effects with synchronized 3 kHz HD haptics
 *  - Live Phone-Mic -> DualSense BT Speaker Intercom (walkie-talkie)
 *  - Local Audio File (MP3 / WAV / M4A / OGG) -> DualSense BT Speaker + synchronized 3 kHz HD haptics
 */
object BluetoothAudioHub {

    private const val TARGET_RATE = 48000
    private const val BLOCK_FRAMES = 512
    private const val PACKET_INTERVAL_NS = 10_666_667L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private val _state = MutableStateFlow(BtAudioHubState())
    val state: StateFlow<BtAudioHubState> = _state.asStateFlow()

    fun stopAll() {
        val wasIntercom = _state.value.intercomActive
        activeJob?.cancel()
        activeJob = null
        BluetoothSpeaker0x36Engine.stopTest()
        BluetoothSpeaker0x36Engine.resetLiveEncoder()
        _state.value = BtAudioHubState()
        if (wasIntercom) {
            runCatching { DsxForegroundService.setIntercomActive(DsxRuntime.appContext, false) }
        }
    }

    /**
     * Plays ultra-snappy Astro's Playroom style chimes, clicks & fanfares straight out of
     * the DualSense built-in Bluetooth speaker (Report 0x36 Opus + synchronized 3 kHz haptics)!
     */
    fun playAstroCue(cue: AstroSoundCue, pitchShift: Double = 1.0) {
        val dev = DsxRuntime.controllerManager.deviceInfo.value.bluetoothDevice ?: return
        if (!DsxRuntime.shizukuBridge.status.value.hidHostBound) return
        if (_state.value.intercomActive || _state.value.filePlaying) return

        activeJob?.cancel()
        activeJob = scope.launch {
            BluetoothSpeaker0x36Engine.sendSpeakerSetup0x31()
            delay(18)

            val pcm512 = ShortArray(BLOCK_FRAMES * 2)
            val hap64 = ByteArray(64)
            var sampleIdx = 0L
            var nextDeadlineNs = System.nanoTime()

            try {
                for (pkt in 0 until cue.packets) {
                    if (!isActive) break
                    val progress = pkt.toFloat() / cue.packets.toFloat()
                    for (i in 0 until BLOCK_FRAMES) {
                        val t = sampleIdx.toDouble() / TARGET_RATE
                        val v = when (cue) {
                            AstroSoundCue.BUTTON_POP -> {
                                val f = (660.0 + 420.0 * progress) * pitchShift
                                sin(2.0 * PI * f * t) * exp(-14.0 * t) * 0.72
                            }
                            AstroSoundCue.TRIGGER_SNAP -> {
                                val click = if (t < 0.045) (Random.nextDouble() * 1.4 - 0.7) * exp(-60.0 * t) else 0.0
                                val spring = sin(2.0 * PI * (320.0 + 540.0 * progress) * t) * exp(-10.0 * t) * 0.65
                                (click + spring).coerceIn(-0.95, 0.95)
                            }
                            AstroSoundCue.BOT_CLINK -> {
                                val f = (1180.0 * pitchShift)
                                (sin(2.0 * PI * f * t) * 0.55 + sin(2.0 * PI * f * 1.5 * t) * 0.30) * exp(-18.0 * t)
                            }
                            AstroSoundCue.STAGE_CLEAR -> {
                                val f = when {
                                    progress < 0.33f -> 587.33 // D5
                                    progress < 0.66f -> 739.99 // F#5
                                    else -> 880.00             // A5
                                }
                                (sin(2.0 * PI * f * t) * 0.6 + sin(2.0 * PI * f * 2.0 * t) * 0.18) * (1.0 - progress * 0.6)
                            }
                            AstroSoundCue.ASTRO_LAUNCH -> {
                                val f = when {
                                    progress < 0.22f -> 523.25 // C5
                                    progress < 0.44f -> 659.25 // E5
                                    progress < 0.66f -> 783.99 // G5
                                    else -> 1046.50            // C6
                                }
                                val env = (1.0 - (progress - 0.75).coerceAtLeast(0.0) / 0.25).coerceIn(0.0, 1.0)
                                (sin(2.0 * PI * f * t) * 0.58 + sin(2.0 * PI * f * 1.5 * t) * 0.22) * env
                            }
                        }
                        val sample = (v * 1.15 * Short.MAX_VALUE)
                            .toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        pcm512[i * 2] = sample
                        pcm512[i * 2 + 1] = sample
                        sampleIdx++
                    }

                    fillHapticsFrom512(pcm512, hap64, DsxRuntime.settings.value.hdMasterStrength * 0.9f)
                    BluetoothSpeaker0x36Engine.sendLive512StereoFrame(pcm512, hap64, logFirstPacket = false)

                    nextDeadlineNs += PACKET_INTERVAL_NS
                    val waitMs = (nextDeadlineNs - System.nanoTime()) / 1_000_000L
                    if (waitMs > 0) delay(waitMs) else nextDeadlineNs = System.nanoTime()
                }
            } finally {
                flushSilence()
            }
        }
    }

    fun playSoundEffect(effect: BtSoundEffect) {
        if (_state.value.activeSoundEffect == effect) {
            stopAll()
            return
        }
        stopAll()
        WaveHaptics0x32Engine.stopDemo()
        HdHapticsEngine.stopPattern()

        _state.value = _state.value.copy(activeSoundEffect = effect)
        DsxRuntime.shizukuBridge.log("BT Soundboard (0x36): ${effect.titleRu}")

        activeJob = scope.launch {
            BluetoothSpeaker0x36Engine.sendSpeakerSetup0x31()
            delay(30)

            val pcm512 = ShortArray(BLOCK_FRAMES * 2)
            val hap64 = ByteArray(64)
            var sampleIdx = 0L
            var nextDeadlineNs = System.nanoTime()

            try {
                for (pkt in 0 until effect.durationPackets) {
                    if (!isActive) break
                    val s = DsxRuntime.settings.value
                    val gain = s.btSpeakerSoftwareGain.coerceIn(0.3f, 2.5f)
                    val progress = pkt.toFloat() / effect.durationPackets.toFloat()

                    for (i in 0 until BLOCK_FRAMES) {
                        val t = sampleIdx.toDouble() / TARGET_RATE
                        val v = synthesizeEffectSample(effect, t, progress)
                        val scaled = (v * gain * Short.MAX_VALUE)
                            .toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        pcm512[i * 2] = scaled
                        pcm512[i * 2 + 1] = scaled
                        sampleIdx++
                    }

                    // Synchronized 3 kHz HD haptics (downsample 512 -> 32)
                    if (s.btSpeakerWithHaptics) {
                        fillHapticsFrom512(pcm512, hap64, s.hdMasterStrength)
                    } else {
                        hap64.fill(0)
                    }

                    BluetoothSpeaker0x36Engine.sendLive512StereoFrame(
                        pcm512Stereo = pcm512,
                        haptics64Bytes = hap64,
                        logFirstPacket = (pkt == 0)
                    )

                    nextDeadlineNs += PACKET_INTERVAL_NS
                    val waitMs = (nextDeadlineNs - System.nanoTime()) / 1_000_000L
                    if (waitMs > 0) delay(waitMs) else nextDeadlineNs = System.nanoTime()
                }
            } finally {
                flushSilence()
                _state.value = _state.value.copy(activeSoundEffect = null)
            }
        }
    }

    private fun synthesizeEffectSample(effect: BtSoundEffect, t: Double, progress: Float): Double {
        return when (effect) {
            BtSoundEffect.TROPHY -> {
                // Iconic sparkling PlayStation trophy triad (G5 -> B5 -> D6 -> G6)
                val noteFreq = when {
                    t < 0.14 -> 783.99
                    t < 0.28 -> 987.77
                    t < 0.44 -> 1174.66
                    else -> 1567.98
                }
                val env = exp(-2.2 * (t - 0.1).coerceAtLeast(0.0)) * (1.0 - progress).coerceIn(0.0, 1.0)
                (sin(2.0 * PI * noteFreq * t) * 0.55 +
                    sin(2.0 * PI * (noteFreq * 1.5) * t) * 0.20 +
                    sin(2.0 * PI * 392.0 * t) * 0.18) * env
            }

            BtSoundEffect.RELOAD -> {
                // Crisp 2-stage mechanical bolt click
                val click1 = if (t < 0.08) exp(-55.0 * t) * (Random.nextDouble() * 1.6 - 0.8 + sin(2.0 * PI * 1400.0 * t)) else 0.0
                val click2 = if (t in 0.22..0.38) exp(-35.0 * (t - 0.22)) * (sin(2.0 * PI * 920.0 * t) * 0.7 + (Random.nextDouble() - 0.5)) else 0.0
                (click1 + click2).coerceIn(-0.95, 0.95)
            }

            BtSoundEffect.SONAR -> {
                val env = exp(-3.5 * t)
                sin(2.0 * PI * 1320.0 * t) * env * 0.80
            }

            BtSoundEffect.LASER -> {
                val freq = 1800.0 * exp(-5.0 * t) + 140.0
                val env = (1.0 - progress).coerceIn(0.0, 1.0)
                sin(2.0 * PI * freq * t) * env * 0.78
            }

            BtSoundEffect.NOTIFY -> {
                if (t < 0.32) {
                    sin(2.0 * PI * 880.0 * t) * exp(-6.0 * t) * 0.75
                } else {
                    val lt = t - 0.32
                    sin(2.0 * PI * 1174.66 * lt) * exp(-5.0 * lt) * 0.75
                }
            }

            BtSoundEffect.SIREN -> {
                val mod = 620.0 + 360.0 * sin(2.0 * PI * 2.8 * t)
                val env = (1.0 - (progress - 0.85).coerceAtLeast(0.0) / 0.15).coerceIn(0.0, 1.0)
                sin(2.0 * PI * mod * t) * 0.68 * env
            }
        }
    }

    /**
     * Live Intercom: speaks into the phone microphone and broadcasts in real time out of the
     * DualSense Speaker (or 3.5mm headset jack) over Bluetooth Report 0x36!
     */
    @SuppressLint("MissingPermission")
    fun toggleIntercom() {
        if (_state.value.intercomActive) {
            stopAll()
            return
        }
        stopAll()
        WaveHaptics0x32Engine.stopDemo()
        HdHapticsEngine.stopPattern()

        _state.value = _state.value.copy(intercomActive = true, intercomLevel = 0f)
        runCatching { DsxForegroundService.setIntercomActive(DsxRuntime.appContext, true) }
        DsxRuntime.shizukuBridge.log("Рация (Мик телефона → BT динамик DualSense 0x36) запущена")

        activeJob = scope.launch {
            BluetoothSpeaker0x36Engine.sendSpeakerSetup0x31()
            delay(30)

            val minBuf = AudioRecord.getMinBufferSize(
                TARGET_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val recorder = runCatching {
                AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(TARGET_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .build()
            }.onFailure {
                DsxRuntime.shizukuBridge.log("Ошибка микрофона рации: ${it.message}")
            }.getOrNull()

            if (recorder == null) {
                _state.value = _state.value.copy(intercomActive = false, intercomLevel = 0f)
                return@launch
            }

            val mono512 = ShortArray(BLOCK_FRAMES)
            val stereo512 = ShortArray(BLOCK_FRAMES * 2)
            val hap64 = ByteArray(64)
            var firstLogged = false

            try {
                recorder.startRecording()
                while (isActive) {
                    val read = recorder.read(mono512, 0, BLOCK_FRAMES)
                    if (read <= 0) continue

                    val s = DsxRuntime.settings.value
                    val gain = s.btSpeakerSoftwareGain.coerceIn(0.3f, 2.5f) * 1.35f
                    var sumSq = 0.0
                    for (i in 0 until BLOCK_FRAMES) {
                        val raw = if (i < read) mono512[i].toFloat() else 0f
                        val norm = raw / 32768f
                        sumSq += (norm * norm)
                        val boosted = (raw * gain).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        stereo512[i * 2] = boosted
                        stereo512[i * 2 + 1] = boosted
                    }
                    val rms = sqrt(sumSq / BLOCK_FRAMES).toFloat()
                    _state.value = _state.value.copy(intercomLevel = (rms * 4.0f).coerceIn(0f, 1f))

                    if (s.btSpeakerWithHaptics) {
                        fillHapticsFrom512(stereo512, hap64, s.hdMasterStrength * 0.7f)
                    } else {
                        hap64.fill(0)
                    }

                    BluetoothSpeaker0x36Engine.sendLive512StereoFrame(
                        pcm512Stereo = stereo512,
                        haptics64Bytes = hap64,
                        logFirstPacket = !firstLogged
                    )
                    firstLogged = true
                }
            } catch (e: Exception) {
                DsxRuntime.shizukuBridge.log("Рация остановлена: ${e.message}")
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                flushSilence()
                _state.value = _state.value.copy(intercomActive = false, intercomLevel = 0f)
                runCatching { DsxForegroundService.setIntercomActive(DsxRuntime.appContext, false) }
            }
        }
    }

    /**
     * Decodes any local audio file (MP3, WAV, M4A, OGG, FLAC) using Android MediaExtractor + MediaCodec
     * and streams it straight to the DualSense Speaker / 3.5mm jack over Bluetooth Report 0x36 Opus!
     */
    fun playAudioFile(context: Context, uri: Uri) {
        stopAll()
        WaveHaptics0x32Engine.stopDemo()
        HdHapticsEngine.stopPattern()

        val displayName = resolveDisplayName(context, uri)
        _state.value = _state.value.copy(filePlaying = true, fileName = displayName, fileLevel = 0f)
        DsxRuntime.shizukuBridge.log("BT Плеер (0x36): $displayName")

        activeJob = scope.launch {
            BluetoothSpeaker0x36Engine.sendSpeakerSetup0x31()
            delay(35)

            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                extractor.setDataSource(context, uri, null)
                var audioTrackIndex = -1
                var format: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val f = extractor.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("audio/")) {
                        audioTrackIndex = i
                        format = f
                        break
                    }
                }
                if (audioTrackIndex < 0 || format == null) {
                    DsxRuntime.shizukuBridge.log("В файле не найдена аудиодорожка")
                    return@launch
                }

                extractor.selectTrack(audioTrackIndex)
                val mime = format.getString(MediaFormat.KEY_MIME)!!
                var srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                var srcChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

                codec = MediaCodec.createDecoderByType(mime)
                codec.configure(format, null, null, 0)
                codec.start()

                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false

                // Ring accumulator for exact 512 stereo frames @ 48 kHz
                val outBlock = ShortArray(BLOCK_FRAMES * 2)
                var outFramesFilled = 0
                val hap64 = ByteArray(64)
                var fracPos = 0.0
                var firstLogged = false
                var nextDeadlineNs = System.nanoTime()

                while (isActive && !outputDone) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(5000)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)!!
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(info, 5000)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = codec.outputFormat
                            srcRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            srcChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0) {
                                outBuf.order(ByteOrder.LITTLE_ENDIAN)
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val totalShorts = info.size / 2
                                val srcShorts = ShortArray(totalShorts)
                                outBuf.asShortBuffer().get(srcShorts)
                                val srcFrames = totalShorts / srcChannels.coerceAtLeast(1)

                                val ratio = srcRate.toDouble() / TARGET_RATE.toDouble()
                                val s = DsxRuntime.settings.value
                                val gain = s.btSpeakerSoftwareGain.coerceIn(0.3f, 2.5f)

                                var pos = fracPos
                                while (pos < srcFrames && isActive) {
                                    val idx = pos.toInt().coerceIn(0, (srcFrames - 1).coerceAtLeast(0))
                                    val lRaw: Float
                                    val rRaw: Float
                                    if (srcChannels >= 2) {
                                        lRaw = srcShorts[idx * srcChannels].toFloat()
                                        rRaw = srcShorts[idx * srcChannels + 1].toFloat()
                                    } else {
                                        lRaw = srcShorts[idx].toFloat()
                                        rRaw = lRaw
                                    }

                                    outBlock[outFramesFilled * 2] = (lRaw * gain).toInt()
                                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                                    outBlock[outFramesFilled * 2 + 1] = (rRaw * gain).toInt()
                                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                                    outFramesFilled++

                                    if (outFramesFilled >= BLOCK_FRAMES) {
                                        // Update VU level
                                        var sumSq = 0.0
                                        for (k in 0 until BLOCK_FRAMES) {
                                            val n = outBlock[k * 2] / 32768.0
                                            sumSq += n * n
                                        }
                                        val rms = sqrt(sumSq / BLOCK_FRAMES).toFloat()
                                        _state.value = _state.value.copy(fileLevel = (rms * 2.5f).coerceIn(0f, 1f))

                                        val curSettings = DsxRuntime.settings.value
                                        if (curSettings.btSpeakerWithHaptics) {
                                            fillHapticsFrom512(outBlock, hap64, curSettings.hdMasterStrength)
                                        } else {
                                            hap64.fill(0)
                                        }

                                        BluetoothSpeaker0x36Engine.sendLive512StereoFrame(
                                            pcm512Stereo = outBlock,
                                            haptics64Bytes = hap64,
                                            logFirstPacket = !firstLogged
                                        )
                                        firstLogged = true
                                        outFramesFilled = 0

                                        nextDeadlineNs += PACKET_INTERVAL_NS
                                        val waitMs = (nextDeadlineNs - System.nanoTime()) / 1_000_000L
                                        if (waitMs > 0) delay(waitMs) else nextDeadlineNs = System.nanoTime()
                                    }
                                    pos += ratio
                                }
                                fracPos = (pos - srcFrames).coerceAtLeast(0.0)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                DsxRuntime.shizukuBridge.log("BT Плеер ошибка: ${e.message}")
            } finally {
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                runCatching { extractor.release() }
                flushSilence()
                _state.value = _state.value.copy(filePlaying = false, fileLevel = 0f)
            }
        }
    }

    private fun fillHapticsFrom512(stereo512: ShortArray, hap64: ByteArray, strength: Float) {
        val scale = strength.coerceIn(0.1f, 1f) * 1.9f
        for (k in 0 until 32) {
            var accL = 0f
            var accR = 0f
            val base = k * 16
            for (j in 0 until 16) {
                accL += stereo512[(base + j) * 2] / 32768f
                accR += stereo512[(base + j) * 2 + 1] / 32768f
            }
            hap64[k * 2] = ((accL / 16f) * scale * 124f).toInt().coerceIn(-127, 127).toByte()
            hap64[k * 2 + 1] = ((accR / 16f) * scale * 124f).toInt().coerceIn(-127, 127).toByte()
        }
    }

    private suspend fun flushSilence() {
        val zeroPcm = ShortArray(BLOCK_FRAMES * 2)
        val zeroHap = ByteArray(64)
        repeat(8) {
            BluetoothSpeaker0x36Engine.sendLive512StereoFrame(zeroPcm, zeroHap, logFirstPacket = false)
            delay(10)
        }
        BluetoothSpeaker0x36Engine.resetLiveEncoder()
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "Аудиофайл"
    }
}
