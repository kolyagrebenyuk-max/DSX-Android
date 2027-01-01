package com.dsx.android.controller

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbManager
import com.dsx.android.data.DsxRuntime
import com.dsx.android.protocol.AudioOutputRoute
import com.dsx.android.protocol.DualSenseOutputState
import com.dsx.android.protocol.DualSenseProtocol

/**
 * Unmutes the Sony DualSense USB Speaker Amplifier & configures USB audio routing by sending
 * a 48-byte USB HID Output Report 0x02 (audio_control=0x30, audio_control2=0x02, speaker_vol=0x64)
 * ONLY on HID Interface 3 (leaving USB Audio Interfaces 0/1/2 attached to Android!).
 */
class UsbDualSenseHelper(private val context: Context) {

    companion object {
        const val ACTION_USB_PERMISSION = "com.dsx.android.USB_PERMISSION"
    }

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager

    fun findUsbDualSense(): UsbDevice? {
        return usbManager.deviceList.values.firstOrNull { dev ->
            dev.vendorId == DualSenseProtocol.SONY_VENDOR_ID &&
                (dev.productId == DualSenseProtocol.DUALSENSE_PRODUCT_ID ||
                    dev.productId == DualSenseProtocol.DUALSENSE_EDGE_PRODUCT_ID)
        }
    }

    fun hasUsbPermission(): Boolean {
        val dev = findUsbDualSense() ?: return false
        return usbManager.hasPermission(dev)
    }

    fun requestUsbPermission(): Boolean {
        val dev = findUsbDualSense() ?: return false
        if (usbManager.hasPermission(dev)) return true
        val pi = PendingIntent.getBroadcast(
            context,
            0,
            Intent(ACTION_USB_PERMISSION).setPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE
        )
        usbManager.requestPermission(dev, pi)
        DsxRuntime.shizukuBridge.log("Запрошено USB-разрешение для ${dev.productName ?: "DualSense"}")
        return false
    }

    /**
     * Sends USB Report 0x02 to unmute the internal speaker preamp & set volume/route.
     * Immediately releases HID interface afterward so gamepad & USB audio stay operational.
     */
    fun sendUsbSpeakerUnmute(
        speakerVolume: Int = 0x64,
        headphoneVolume: Int = 0x7F,
        micVolume: Int = 0x40,
        micMuted: Boolean = false,
        route: AudioOutputRoute = AudioOutputRoute.SPEAKER
    ): Result<String> {
        val dev = findUsbDualSense()
            ?: return Result.failure(IllegalStateException("DualSense по USB не найден"))

        if (!usbManager.hasPermission(dev)) {
            requestUsbPermission()
            return Result.failure(SecurityException("Нужно подтвердить USB-доступ в окне Android"))
        }

        // Find ONLY the HID interface (class = USB_CLASS_HID = 3), NEVER touch Audio interfaces (class 1)!
        val hidInterface = (0 until dev.interfaceCount)
            .map { dev.getInterface(it) }
            .firstOrNull { it.interfaceClass == UsbConstants.USB_CLASS_HID }
            ?: return Result.failure(IllegalStateException("HID-интерфейс на USB DualSense не найден"))

        var outEndpoint: UsbEndpoint? = null
        for (i in 0 until hidInterface.endpointCount) {
            val ep = hidInterface.getEndpoint(i)
            if (ep.direction == UsbConstants.USB_DIR_OUT && ep.type == UsbConstants.USB_ENDPOINT_XFER_INT) {
                outEndpoint = ep
                break
            }
        }

        val state = DualSenseOutputState(
            enableTriggers = false,
            enableRumble = false,
            enableAudioControl = true,
            headphoneVolume = headphoneVolume,
            speakerVolume = speakerVolume,
            speakerPreampGain = 0x02,
            micVolume = micVolume,
            micMuted = micMuted,
            audioOutputRoute = route,
            enableMuteLed = true,
            muteLed = if (micMuted) 1 else 0
        )
        val packet = DualSenseProtocol.buildUsbOutputReport(state)

        val conn = usbManager.openDevice(dev)
            ?: return Result.failure(IllegalStateException("Не удалось открыть USB-устройство"))

        return try {
            val claimed = conn.claimInterface(hidInterface, true)
            if (!claimed) {
                return Result.failure(IllegalStateException("Не удалось захватить HID-интерфейс"))
            }
            val written = if (outEndpoint != null) {
                conn.bulkTransfer(outEndpoint, packet, packet.size, 500)
            } else {
                // HID SET_REPORT fallback (bmRequestType=0x21, bRequest=0x09, wValue=0x0202, wIndex=interfaceId)
                conn.controlTransfer(0x21, 0x09, 0x0202, hidInterface.id, packet, packet.size, 500)
            }
            conn.releaseInterface(hidInterface)
            if (written >= 0) {
                val msg = "USB 0x02 OK ($written B): динамик разблокирован (preamp=2, route=${route.name})"
                DsxRuntime.shizukuBridge.log(msg)
                Result.success(msg)
            } else {
                val msg = "USB 0x02 ошибка записи (code=$written)"
                DsxRuntime.shizukuBridge.log(msg)
                Result.failure(RuntimeException(msg))
            }
        } finally {
            conn.close()
        }
    }
}
