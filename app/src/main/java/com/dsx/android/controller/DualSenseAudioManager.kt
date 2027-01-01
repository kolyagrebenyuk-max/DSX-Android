package com.dsx.android.controller

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import com.dsx.android.data.DsxRuntime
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
import kotlin.math.sqrt

data class DualSenseAudioStatus(
    val usbDualSenseDetected: Boolean = false,
    val usbSpeakerFound: Boolean = false,
    val usbSpeakerName: String = "Не обнаружен (нужен USB)",
    val usbMicFound: Boolean = false,
    val usbMicName: String = "Не обнаружен (нужен USB)",
    val micMonitoring: Boolean = false,
    val micLevel: Float = 0f,
    val speakerTesting: Boolean = false
)

/**
 * Detects and drives DualSense USB Audio Speaker & Microphone endpoints when connected via USB-C.
 * Key fixes for Android USB DualSense speaker:
 *  1) Sends USB HID Report 0x02 (audio_control=0x30, audio_control2=0x02) to unmute the internal speaker amp!
 *  2) Plays 48 kHz STEREO PCM (because DualSense PATH_SPEAKER routes the RIGHT channel to the mono speaker!).
 *  3) Matches generic "USB-Audio" / TYPE_USB_DEVICE names used by Android/OriginOS kernels.
 */
class DualSenseAudioManager(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val usbHelper = UsbDualSenseHelper(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow(DualSenseAudioStatus())
    val status: StateFlow<DualSenseAudioStatus> = _status.asStateFlow()

    @Volatile
    private var usbSpeakerDevice: AudioDeviceInfo? = null

    @Volatile
    private var usbMicDevice: AudioDeviceInfo? = null

    private var micJob: Job? = null
    private var speakerJob: Job? = null

    fun scanUsbAudioDevices() {
        val usbPad = usbHelper.findUsbDualSense()
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val inputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)

        val speaker = outputs.firstOrNull { isDualSenseNamedUsb(it) }
            ?: outputs.firstOrNull { isAnyUsbAudioDevice(it) }
        val mic = inputs.firstOrNull { isDualSenseNamedUsb(it) }
            ?: inputs.firstOrNull { isAnyUsbAudioDevice(it) }

        usbSpeakerDevice = speaker
        usbMicDevice = mic

        _status.value = _status.value.copy(
            usbDualSenseDetected = usbPad != null,
            usbSpeakerFound = speaker != null,
            usbSpeakerName = speaker?.let { "${it.productName} (type=${it.type})" } ?: "Не обнаружен (нужен USB)",
            usbMicFound = mic != null,
            usbMicName = mic?.let { "${it.productName} (type=${it.type})" } ?: "Не обнаружен (нужен USB)"
        )
    }

    private fun isAnyUsbAudioDevice(info: AudioDeviceInfo): Boolean {
        return info.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            info.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            info.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
    }

    private fun isDualSenseNamedUsb(info: AudioDeviceInfo): Boolean {
        if (!isAnyUsbAudioDevice(info)) return false
        val name = info.productName?.toString().orEmpty()
        return name.contains("DualSense", ignoreCase = true) ||
            name.contains("Wireless Controller", ignoreCase = true) ||
            name.contains("Sony", ignoreCase = true)
    }

    /**
     * Unmutes DualSense USB speaker amplifier via USB Report 0x02 and plays a crisp 48 kHz STEREO
     * PS5 chime (so both L and R channels are active -> internal speaker plays loudly!).
     */
    fun playSpeakerTestChime(forceUsbOnly: Boolean = true): Boolean {
        scanUsbAudioDevices()
        val target = usbSpeakerDevice
        if (forceUsbOnly && target == null) return false

        // First unmute the DualSense speaker hardware amp via USB 0x02 if connected over USB!
        if (usbHelper.findUsbDualSense() != null) {
            val s = DsxRuntime.settings.value
            usbHelper.sendUsbSpeakerUnmute(
                speakerVolume = s.speakerVolume.coerceIn(0x40, 0xFF),
                headphoneVolume = s.headphoneVolume,
                micVolume = s.micVolume,
                micMuted = s.micMuted,
                route = s.audioOutputRoute
            )
        }

        speakerJob?.cancel()
        speakerJob = scope.launch {
            _status.value = _status.value.copy(speakerTesting = true)
            delay(40)
            val sampleRate = 48000
            val durationSec = 0.9
            val frames = (sampleRate * durationSec).toInt()
            // STEREO (2 channels) so Right channel reaches DualSense internal speaker (PATH_SPEAKER=0x30)!
            val pcmStereo = ShortArray(frames * 2)

            for (i in 0 until frames) {
                val t = i.toDouble() / sampleRate
                val freq = when {
                    t < 0.28 -> 523.25
                    t < 0.56 -> 659.25
                    else -> 783.99
                }
                val segT = t % 0.28
                val env = (1.0 - (segT / 0.30)).coerceIn(0.0, 1.0)
                val sample = (sin(2.0 * PI * freq * t) * env * 0.72 * Short.MAX_VALUE)
                    .toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                pcmStereo[i * 2] = sample
                pcmStereo[i * 2 + 1] = sample
            }

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(pcmStereo.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
            }.getOrNull()

            if (track != null) {
                if (target != null) {
                    track.setPreferredDevice(target)
                }
                track.write(pcmStereo, 0, pcmStereo.size)
                track.play()
                delay(950)
                runCatching { track.stop() }
                runCatching { track.release() }
            }
            _status.value = _status.value.copy(speakerTesting = false)
        }
        return true
    }

    @SuppressLint("MissingPermission")
    fun toggleMicMonitor(): Boolean {
        if (micJob?.isActive == true) {
            stopMicMonitor()
            return false
        }
        scanUsbAudioDevices()
        val target = usbMicDevice ?: return false

        // Ensure USB mic is unmuted via USB 0x02
        if (usbHelper.findUsbDualSense() != null) {
            usbHelper.sendUsbSpeakerUnmute(micMuted = false)
        }

        micJob = scope.launch {
            val sampleRate = 48000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val recorder = runCatching {
                AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .build()
            }.getOrNull() ?: return@launch

            recorder.setPreferredDevice(target)
            val buf = ShortArray(1024)
            _status.value = _status.value.copy(micMonitoring = true)
            try {
                recorder.startRecording()
                while (isActive) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (read <= 0) continue
                    var sum = 0.0
                    for (i in 0 until read) {
                        val n = buf[i] / 32768.0
                        sum += n * n
                    }
                    val rms = sqrt(sum / read).toFloat()
                    _status.value = _status.value.copy(micLevel = (rms * 4.5f).coerceIn(0f, 1f))
                }
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                _status.value = _status.value.copy(micMonitoring = false, micLevel = 0f)
            }
        }
        return true
    }

    fun stopMicMonitor() {
        micJob?.cancel()
        micJob = null
        _status.value = _status.value.copy(micMonitoring = false, micLevel = 0f)
    }
}
