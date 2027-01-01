package com.dsx.android.protocol

import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32

enum class TriggerMode(val titleRu: String, val descriptionRu: String) {
    OFF("Выкл", "Обычный мягкий ход курка"),
    RESISTANCE("Сопротивление", "Равномерная тугость с заданной точки (0x01)"),
    WEAPON("Оружие (щелчок)", "Упор-ступенька со срывом, как спуск пистолета (0x02)"),
    VIBRATION("Вибрация (автомат)", "Пульсация курка при нажатии (0x06)"),
    SDK_FEEDBACK("PS5 Feedback", "Официальный зонный режим PS5 (0x21)"),
    SDK_WEAPON("PS5 Weapon", "Официальный 2-ступенчатый спуск PS5 (0x25)"),
    SDK_VIBRATION("PS5 Vibration", "Официальная вибрация курка PS5 (0x26)")
}

enum class AudioOutputRoute(val titleRu: String, val controlBits: Int) {
    HEADPHONES("Наушники 3.5мм", 0x00),
    HEADPHONES_MONO("Наушники (моно)", 0x10),
    BOTH("Динамик + Наушники", 0x20),
    SPEAKER("Динамик геймпада", 0x30)
}

enum class MicInputSource(val titleRu: String, val controlBits: Int) {
    INTERNAL("Встроенный мик DualSense", 0x09),
    HEADSET("Мик гарнитуры 3.5 мм", 0x0A)
}

enum class MuteLedMode(val titleRu: String, val byteValue: Int) {
    OFF("Выкл", 0),
    SOLID("Горит", 1),
    PULSE("Мигает", 2)
}

data class TriggerConfig(
    val mode: TriggerMode = TriggerMode.OFF,
    val startPosition: Int = 32,
    val endPosition: Int = 140,
    val force: Int = 220,
    val frequency: Int = 25
)

data class DualSenseOutputState(
    val leftTrigger: TriggerConfig = TriggerConfig(),
    val rightTrigger: TriggerConfig = TriggerConfig(),
    val enableTriggers: Boolean = true,
    val rumbleLeft: Int = 0,
    val rumbleRight: Int = 0,
    val enableRumble: Boolean = false,
    /** Sony's Improved HD Voice-Coil Rumble Emulation (valid_flag2 = 0x04) */
    val useImprovedHdRumble: Boolean = true,
    /** 0 = 100% full motor power, 1..7 = reduced power */
    val hapticPowerReduction: Int = 0,
    // Audio / Speaker / Microphone controls
    val enableAudioControl: Boolean = false,
    val headphoneVolume: Int = 0x7F,   // 0..127
    val speakerVolume: Int = 0x64,     // 0..255 (0x64 = Sony max clean speaker level)
    val speakerPreampGain: Int = 0x02, // 0..7 (2 = standard Sony preamp gain)
    val micVolume: Int = 0x30,         // 0..64
    val micMuted: Boolean = false,
    val micInputSource: MicInputSource = MicInputSource.INTERNAL,
    val audioOutputRoute: AudioOutputRoute = AudioOutputRoute.SPEAKER,
    val muteLed: Int = 0,
    val enableMuteLed: Boolean = false,
    // Lightbar & Player LEDs
    val lightbarRed: Int = 0,
    val lightbarGreen: Int = 120,
    val lightbarBlue: Int = 255,
    val enableLightbar: Boolean = false,
    val playerLeds: Int = 0x04,
    val enablePlayerLeds: Boolean = false
)

/**
 * Complete verified Sony DualSense HID Output Report encoder:
 * - USB Report 0x02 (48 bytes): Unmutes USB speaker preamp (audio_control2=0x02, audio_control=0x30) + triggers/LED
 * - BT Report 0x31 (78 bytes): Triggers, HD rumble (valid_flag2=0x04), RGB, Player LEDs, Mute LED, Speaker setup
 * - BT Report 0x32 (142 bytes): Real 3 kHz 8-bit stereo HD Haptics (verified against dualsense-bt-haptics: 0x90 init + data[9]=0xFF)
 * - BT Report 0x36 (398 bytes): Real Bluetooth Speaker (Opus 48kHz stereo 10ms CBR 160kbps = 200B in 0x13) + 3kHz HD Haptics (0x12)
 */
object DualSenseProtocol {

    const val SONY_VENDOR_ID = 0x054C
    const val DUALSENSE_PRODUCT_ID = 0x0CE6
    const val DUALSENSE_EDGE_PRODUCT_ID = 0x0DF2

    private const val USB_REPORT_ID_0X02: Byte = 0x02
    private const val BT_REPORT_ID_0X31: Byte = 0x31
    private const val BT_REPORT_ID_0X32: Byte = 0x32
    private const val BT_REPORT_ID_0X36: Byte = 0x36
    private const val DS_OUTPUT_TAG: Byte = 0x10
    private const val BT_CRC_SEED: Byte = 0xA2.toByte()

    private const val USB_REPORT_0X02_LENGTH = 48
    private const val BT_REPORT_0X31_LENGTH = 78
    private const val BT_REPORT_0X32_LENGTH = 142
    private const val BT_REPORT_0X36_LENGTH = 398

    // valid_flag0 bits
    private const val VALID_FLAG0_COMPATIBLE_VIBRATION = 0x01
    private const val VALID_FLAG0_HAPTICS_SELECT = 0x02
    private const val VALID_FLAG0_RIGHT_TRIGGER_ENABLE = 0x04
    private const val VALID_FLAG0_LEFT_TRIGGER_ENABLE = 0x08
    private const val VALID_FLAG0_HEADPHONE_VOLUME_ENABLE = 0x10
    private const val VALID_FLAG0_SPEAKER_VOLUME_ENABLE = 0x20
    private const val VALID_FLAG0_MIC_VOLUME_ENABLE = 0x40
    private const val VALID_FLAG0_AUDIO_CONTROL_ENABLE = 0x80

    // valid_flag1 bits
    private const val VALID_FLAG1_MIC_MUTE_LED_ENABLE = 0x01
    private const val VALID_FLAG1_POWER_SAVE_ENABLE = 0x02
    private const val VALID_FLAG1_LIGHTBAR_ENABLE = 0x04
    private const val VALID_FLAG1_PLAYER_LEDS_ENABLE = 0x10
    private const val VALID_FLAG1_AUDIO_CONTROL2_ENABLE = 0x80

    // valid_flag2 bits
    private const val VALID_FLAG2_COMPATIBLE_VIBRATION2 = 0x04

    private val seq31 = AtomicInteger(0)
    private val seq32 = AtomicInteger(0)
    private val seq36 = AtomicInteger(0)
    private val audioCounter32 = AtomicInteger(0)
    private val audioCounter36 = AtomicInteger(0)

    /**
     * Builds a 48-byte USB HID Output Report 0x02.
     * Essential over USB-C to unmute the DualSense speaker amplifier (audio_control=0x30, audio_control2=0x02)!
     */
    fun buildUsbOutputReport(state: DualSenseOutputState): ByteArray {
        val report = ByteArray(USB_REPORT_0X02_LENGTH)
        report[0] = USB_REPORT_ID_0X02
        fillCommonPayload(report, commonOffset = 1, state = state)
        return report
    }

    /**
     * Builds a 78-byte Bluetooth HID Output Report 0x31 with IEEE CRC-32 seeded with 0xA2.
     */
    fun buildBluetoothOutputReport(state: DualSenseOutputState): ByteArray {
        val report = ByteArray(BT_REPORT_0X31_LENGTH)
        val seq = seq31.getAndIncrement() and 0x0F
        report[0] = BT_REPORT_ID_0X31
        report[1] = (seq shl 4).toByte()
        report[2] = DS_OUTPUT_TAG
        fillCommonPayload(report, commonOffset = 3, state = state)
        appendCrc32(report, 74)
        return report
    }

    /**
     * Exact speaker-unmute 0x31 setup packet verified from DS5_Bridge / LinuxAudio4Dualsense5.
     */
    fun buildBluetoothSpeakerSetupReport(
        speakerVolume: Int = 0x64,
        preampGain: Int = 0x02,
        route: AudioOutputRoute = AudioOutputRoute.SPEAKER
    ): ByteArray {
        val report = ByteArray(BT_REPORT_0X31_LENGTH)
        val seq = seq31.getAndIncrement() and 0x0F
        report[0] = BT_REPORT_ID_0X31
        report[1] = (seq shl 4).toByte()
        report[2] = DS_OUTPUT_TAG
        val c = 3
        report[c + 0] = (VALID_FLAG0_AUDIO_CONTROL_ENABLE or VALID_FLAG0_SPEAKER_VOLUME_ENABLE or VALID_FLAG0_HEADPHONE_VOLUME_ENABLE).toByte()
        report[c + 1] = VALID_FLAG1_AUDIO_CONTROL2_ENABLE.toByte()
        report[c + 4] = 0x7F // headphone volume
        report[c + 5] = speakerVolume.coerceIn(0, 0xFF).toByte()
        report[c + 7] = route.controlBits.toByte() // 0x30 = pure internal speaker
        report[c + 37] = preampGain.coerceIn(0, 7).toByte() // audio_control2 = preamp gain!
        appendCrc32(report, 74)
        return report
    }

    /**
     * Verified 142-byte Report 0x32 initialization packet (from awalol/dualsense-bt-haptics Program.cs)
     * that switches DualSense voice-coil actuators out of legacy rumble into true 3 kHz HD audio-haptics mode!
     */
    fun buildBluetoothHaptics0x32InitReport(r: Int = 0, g: Int = 140, b: Int = 255): ByteArray {
        val report = ByteArray(BT_REPORT_0X32_LENGTH)
        report[0] = BT_REPORT_ID_0X32
        report[1] = 0x10
        // Sub-packet 0x10 (sized = 0x90, length = 63 = 0x3F)
        report[2] = 0x90.toByte()
        report[3] = 0x3F
        // SetStateData (47 bytes starting at index 4)
        // valid_flag0 = 0xFD (BIT1 haptics_select = 0 -> enables true audio haptics!)
        // valid_flag1 = 0xF7
        val stateInit = byteArrayOf(
            0xFD.toByte(), 0xF7.toByte(), 0x00, 0x00,
            0x7F, 0x64, // headphone_vol, speaker_vol
            0x00, 0x09, // mic_vol=0, audio_control=0x09
            0x00, 0x10, // mute_led=0, power_save=mic_mute (0x10)
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, // R2
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, // L2
            0x00, 0x00, 0x00, 0x00, 0x00, // reserved/timestamp
            0x0A, // audio_control2 (speaker preamp + haptic gain)
            0x07, // valid_flag2
            0x00, 0x00, 0x02, 0x01, 0x04,
            r.coerceIn(0, 255).toByte(),
            g.coerceIn(0, 255).toByte(),
            b.coerceIn(0, 255).toByte()
        )
        System.arraycopy(stateInit, 0, report, 4, stateInit.size)
        appendCrc32(report, 138)
        return report
    }

    /**
     * Verified 142-byte Report 0x32 carrying 64 bytes of 3 kHz 8-bit signed stereo PCM
     * directly to DualSense voice-coil HD actuators (~10.67 ms per packet).
     * Key fix: byte[9] = 0xFF (non-zero gain/queue byte required by DualSense firmware!).
     */
    fun buildBluetoothHaptics0x32Report(stereo3kHz64Bytes: ByteArray): ByteArray {
        val report = ByteArray(BT_REPORT_0X32_LENGTH)
        val seq = seq32.getAndIncrement() and 0x0F
        val pktCounter = audioCounter32.getAndIncrement() and 0xFF

        report[0] = BT_REPORT_ID_0X32
        report[1] = (seq shl 4).toByte()

        // Sub-packet 0x11 (config, sized = 0x91, length = 7)
        report[2] = 0x91.toByte()
        report[3] = 0x07
        report[4] = 0xFE.toByte() // bit 0 clear = no mic duplex flood
        report[5] = 0x00
        report[6] = 0x00
        report[7] = 0x00
        report[8] = 0x00
        report[9] = 0xFF.toByte() // CRITICAL: 0xFF unlocks full 3 kHz actuator output!
        report[10] = pktCounter.toByte()

        // Sub-packet 0x12 (haptics PCM, sized = 0x92, length = 64 = 0x40)
        report[11] = 0x92.toByte()
        report[12] = 0x40

        val copyLen = minOf(stereo3kHz64Bytes.size, 64)
        System.arraycopy(stereo3kHz64Bytes, 0, report, 13, copyLen)

        appendCrc32(report, 138)
        return report
    }

    /**
     * Verified 398-byte Report 0x36 (from GeorgLegato/LinuxAudio4Dualsense5 & DS5_Bridge)
     * carrying BOTH:
     *  - Sub-packet 0x12 (64B 3 kHz stereo HD haptics)
     *  - Sub-packet 0x13 (200B Opus 48kHz stereo 10ms CBR 160kbps speaker audio) or 0x16 (3.5mm headset jack)
     */
    fun buildBluetoothSpeaker0x36Report(
        opus200Bytes: ByteArray,
        haptics64Bytes: ByteArray = ByteArray(64),
        useHeadsetJack: Boolean = false,
        speakerVolume: Int = 0x64,
        lightbarRed: Int = 0,
        lightbarGreen: Int = 140,
        lightbarBlue: Int = 255
    ): ByteArray {
        val pkt = ByteArray(BT_REPORT_0X36_LENGTH)
        val seq = seq36.getAndIncrement() and 0x0F
        val counter = audioCounter36.getAndIncrement() and 0xFF

        pkt[0] = BT_REPORT_ID_0X36
        pkt[1] = (seq shl 4).toByte()

        // [2..10] Sub-packet 0x11 (config, mask = 0xFE, 5x buffer_length = 64, counter)
        pkt[2] = 0x91.toByte()
        pkt[3] = 7
        pkt[4] = 0xFE.toByte()
        pkt[5] = 64
        pkt[6] = 64
        pkt[7] = 64
        pkt[8] = 64
        pkt[9] = 64
        pkt[10] = counter.toByte()

        // [11..75] Sub-packet 0x10 (63-byte controller state snapshot with mic hard-muted)
        pkt[11] = 0x90.toByte()
        pkt[12] = 63
        val stateSnapshot = byteArrayOf(
            0xFD.toByte(), 0xE3.toByte(), 0x00, 0x00,
            0x7F, speakerVolume.coerceIn(0, 0xFF).toByte(),
            0x00, 0x09, 0x00, 0x10, // mic_vol=0, audio_ctrl=0x09, mute_led=0, power_save=mic_mute
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x00,
            0x0A, // audio_control2 (speaker preamp gain)
            0x04, 0x00, 0x00, 0x00, 0x01, 0x00,
            lightbarRed.coerceIn(0, 255).toByte(),
            lightbarGreen.coerceIn(0, 255).toByte(),
            lightbarBlue.coerceIn(0, 255).toByte()
        )
        System.arraycopy(stateSnapshot, 0, pkt, 13, stateSnapshot.size)

        // [76..141] Sub-packet 0x12 (64 bytes 3 kHz signed 8-bit stereo HD haptics)
        pkt[76] = 0x92.toByte()
        pkt[77] = 64
        System.arraycopy(haptics64Bytes, 0, pkt, 78, minOf(haptics64Bytes.size, 64))

        // [142..343] Sub-packet 0x13 (internal speaker) or 0x16 (3.5mm headset jack) = 200B Opus
        pkt[142] = ((if (useHeadsetJack) 0x16 else 0x13) or 0x80).toByte()
        pkt[143] = 200.toByte()
        System.arraycopy(opus200Bytes, 0, pkt, 144, minOf(opus200Bytes.size, 200))

        appendCrc32(pkt, BT_REPORT_0X36_LENGTH - 4)
        return pkt
    }

    private fun fillCommonPayload(report: ByteArray, commonOffset: Int, state: DualSenseOutputState) {
        var flag0 = 0
        if (state.enableRumble) {
            flag0 = flag0 or VALID_FLAG0_COMPATIBLE_VIBRATION or VALID_FLAG0_HAPTICS_SELECT
        }
        if (state.enableTriggers) {
            flag0 = flag0 or VALID_FLAG0_RIGHT_TRIGGER_ENABLE or VALID_FLAG0_LEFT_TRIGGER_ENABLE
        }
        if (state.enableAudioControl) {
            flag0 = flag0 or
                VALID_FLAG0_HEADPHONE_VOLUME_ENABLE or
                VALID_FLAG0_SPEAKER_VOLUME_ENABLE or
                VALID_FLAG0_MIC_VOLUME_ENABLE or
                VALID_FLAG0_AUDIO_CONTROL_ENABLE
        }

        var flag1 = 0
        if (state.enableMuteLed) {
            flag1 = flag1 or VALID_FLAG1_MIC_MUTE_LED_ENABLE
        }
        if (state.enableAudioControl) {
            flag1 = flag1 or VALID_FLAG1_POWER_SAVE_ENABLE or VALID_FLAG1_AUDIO_CONTROL2_ENABLE
        }
        if (state.enableLightbar) {
            flag1 = flag1 or VALID_FLAG1_LIGHTBAR_ENABLE
        }
        if (state.enablePlayerLeds) {
            flag1 = flag1 or VALID_FLAG1_PLAYER_LEDS_ENABLE
        }

        report[commonOffset + 0] = flag0.toByte()
        report[commonOffset + 1] = flag1.toByte()
        report[commonOffset + 2] = state.rumbleRight.coerceIn(0, 255).toByte()
        report[commonOffset + 3] = state.rumbleLeft.coerceIn(0, 255).toByte()

        // Audio volumes & routing (+4..+7)
        report[commonOffset + 4] = state.headphoneVolume.coerceIn(0, 0x7F).toByte()
        report[commonOffset + 5] = state.speakerVolume.coerceIn(0, 0xFF).toByte()
        report[commonOffset + 6] = state.micVolume.coerceIn(0, 0x40).toByte()
        report[commonOffset + 7] = ((state.audioOutputRoute.controlBits and 0x30) or (state.micInputSource.controlBits and 0x0F)).toByte()

        // Mute LED (+8) & power save / mic mute (+9)
        report[commonOffset + 8] = state.muteLed.coerceIn(0, 2).toByte()
        report[commonOffset + 9] = if (state.micMuted) 0x10.toByte() else 0x00.toByte()

        // Adaptive Triggers (+10..+20 R2, +21..+31 L2)
        if (state.enableTriggers) {
            writeTriggerEffect(report, offset = commonOffset + 10, config = state.rightTrigger)
            writeTriggerEffect(report, offset = commonOffset + 21, config = state.leftTrigger)
        }

        // +36: motor power reduction (upper nibble = haptic reduction 0..7)
        report[commonOffset + 36] = ((state.hapticPowerReduction.coerceIn(0, 7)) shl 4).toByte()

        // +37: audio_control2 (bits 0..2 = speaker preamp gain! Required to unmute internal speaker!)
        if (state.enableAudioControl) {
            report[commonOffset + 37] = state.speakerPreampGain.coerceIn(0, 7).toByte()
        }

        // +38: valid_flag2 (0x04 = Improved HD Voice-Coil Rumble Emulation)
        if (state.enableRumble && state.useImprovedHdRumble) {
            report[commonOffset + 38] = VALID_FLAG2_COMPATIBLE_VIBRATION2.toByte()
        }

        // +42..+46: LED brightness, player LEDs, RGB Lightbar
        report[commonOffset + 42] = 0x00
        report[commonOffset + 43] = ((state.playerLeds and 0x1F) or 0x20).toByte()
        report[commonOffset + 44] = state.lightbarRed.coerceIn(0, 255).toByte()
        report[commonOffset + 45] = state.lightbarGreen.coerceIn(0, 255).toByte()
        report[commonOffset + 46] = state.lightbarBlue.coerceIn(0, 255).toByte()
    }

    private fun appendCrc32(report: ByteArray, crcOffset: Int) {
        val crc = computeBluetoothCrc32(report, crcOffset)
        report[crcOffset] = (crc and 0xFF).toByte()
        report[crcOffset + 1] = ((crc ushr 8) and 0xFF).toByte()
        report[crcOffset + 2] = ((crc ushr 16) and 0xFF).toByte()
        report[crcOffset + 3] = ((crc ushr 24) and 0xFF).toByte()
    }

    private fun writeTriggerEffect(report: ByteArray, offset: Int, config: TriggerConfig) {
        for (i in 0 until 11) {
            report[offset + i] = 0x00
        }

        val start = config.startPosition.coerceIn(0, 255)
        val end = config.endPosition.coerceIn(0, 255)
        val force = config.force.coerceIn(0, 255)
        val freq = config.frequency.coerceIn(1, 255)

        when (config.mode) {
            TriggerMode.OFF -> report[offset] = 0x05

            TriggerMode.RESISTANCE -> {
                report[offset] = 0x01
                report[offset + 1] = start.coerceAtMost(238).toByte()
                report[offset + 2] = force.toByte()
            }

            TriggerMode.WEAPON -> {
                val safeStart = start.coerceIn(16, 220)
                val safeEnd = end.coerceIn((safeStart + 16).coerceAtMost(240), 255)
                report[offset] = 0x02
                report[offset + 1] = safeStart.toByte()
                report[offset + 2] = safeEnd.toByte()
                report[offset + 3] = force.toByte()
            }

            TriggerMode.VIBRATION -> {
                report[offset] = 0x06
                report[offset + 1] = freq.toByte()
                report[offset + 2] = force.toByte()
                report[offset + 3] = start.coerceAtMost(238).toByte()
            }

            TriggerMode.SDK_FEEDBACK -> {
                val startZone = ((start * 9) / 255).coerceIn(0, 9)
                val strength = ((force * 7) / 255).coerceIn(0, 7)
                var activeZones = 0
                var forceZones = 0L
                for (zone in startZone..9) {
                    activeZones = activeZones or (1 shl zone)
                    forceZones = forceZones or (strength.toLong() shl (3 * zone))
                }
                report[offset] = 0x21
                report[offset + 1] = (activeZones and 0xFF).toByte()
                report[offset + 2] = ((activeZones ushr 8) and 0xFF).toByte()
                report[offset + 3] = (forceZones and 0xFF).toByte()
                report[offset + 4] = ((forceZones ushr 8) and 0xFF).toByte()
                report[offset + 5] = ((forceZones ushr 16) and 0xFF).toByte()
                report[offset + 6] = ((forceZones ushr 24) and 0xFF).toByte()
            }

            TriggerMode.SDK_WEAPON -> {
                val startZone = (2 + (start * 5) / 255).coerceIn(2, 7)
                val endZone = (startZone + 1 + (end * (7 - startZone)) / 255).coerceIn(startZone + 1, 8)
                val strength = ((force * 7) / 255).coerceIn(0, 7)
                val zoneMask = (1 shl startZone) or (1 shl endZone)
                report[offset] = 0x25
                report[offset + 1] = (zoneMask and 0xFF).toByte()
                report[offset + 2] = ((zoneMask ushr 8) and 0xFF).toByte()
                report[offset + 3] = strength.toByte()
            }

            TriggerMode.SDK_VIBRATION -> {
                val startZone = ((start * 9) / 255).coerceIn(0, 9)
                val amplitude = ((force * 7) / 255).coerceIn(0, 7)
                var activeZones = 0
                var ampZones = 0L
                for (zone in startZone..9) {
                    activeZones = activeZones or (1 shl zone)
                    ampZones = ampZones or (amplitude.toLong() shl (3 * zone))
                }
                report[offset] = 0x26
                report[offset + 1] = (activeZones and 0xFF).toByte()
                report[offset + 2] = ((activeZones ushr 8) and 0xFF).toByte()
                report[offset + 3] = (ampZones and 0xFF).toByte()
                report[offset + 4] = ((ampZones ushr 8) and 0xFF).toByte()
                report[offset + 5] = ((ampZones ushr 16) and 0xFF).toByte()
                report[offset + 6] = ((ampZones ushr 24) and 0xFF).toByte()
                report[offset + 9] = freq.toByte()
            }
        }
    }

    fun computeBluetoothCrc32(report: ByteArray, lengthWithoutCrc: Int): Long {
        val crc32 = CRC32()
        crc32.update(BT_CRC_SEED.toInt() and 0xFF)
        crc32.update(report, 0, lengthWithoutCrc)
        return crc32.value
    }

    fun toHexString(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(HEX_CHARS[(b.toInt() ushr 4) and 0x0F])
            sb.append(HEX_CHARS[b.toInt() and 0x0F])
        }
        return sb.toString()
    }

    private val HEX_CHARS = "0123456789ABCDEF".toCharArray()
}
