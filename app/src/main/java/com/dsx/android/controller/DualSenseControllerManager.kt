package com.dsx.android.controller

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.input.InputManager
import android.hardware.lights.Light
import android.hardware.lights.LightState
import android.hardware.lights.LightsManager
import android.hardware.lights.LightsRequest
import android.os.CombinedVibration
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.view.InputDevice
import com.dsx.android.protocol.DualSenseProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DualSenseDeviceInfo(
    val inputDeviceId: Int = -1,
    val name: String = "Не подключён",
    val vendorId: Int = 0,
    val productId: Int = 0,
    val isConnected: Boolean = false,
    val hasRgbLight: Boolean = false,
    val vibratorCount: Int = 0,
    val hasGyro: Boolean = false,
    val batteryPercent: Int? = null,
    val batteryStatus: String = "—",
    val bluetoothDevice: BluetoothDevice? = null,
    val bluetoothAddress: String = "—",
    val gyroX: Float = 0f,
    val gyroY: Float = 0f,
    val gyroZ: Float = 0f
)

class DualSenseControllerManager(private val context: Context) : InputManager.InputDeviceListener {

    private val inputManager = context.getSystemService(Context.INPUT_SERVICE) as InputManager
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _deviceInfo = MutableStateFlow(DualSenseDeviceInfo())
    val deviceInfo: StateFlow<DualSenseDeviceInfo> = _deviceInfo.asStateFlow()

    private val _pairedDualSenseDevices = MutableStateFlow<List<BluetoothDevice>>(emptyList())
    val pairedDualSenseDevices: StateFlow<List<BluetoothDevice>> = _pairedDualSenseDevices.asStateFlow()

    @Volatile
    private var activeInputDevice: InputDevice? = null

    @Volatile
    private var lightsSession: LightsManager.LightsSession? = null

    @Volatile
    private var rgbLight: Light? = null

    @Volatile
    private var sensorManager: SensorManager? = null

    @Volatile
    private var foregroundActive: Boolean = false

    private val gyroListener = object : SensorEventListener {
        private var lastEmitMs = 0L
        override fun onSensorChanged(event: SensorEvent) {
            val now = System.currentTimeMillis()
            if (now - lastEmitMs < 80) return
            lastEmitMs = now
            _deviceInfo.value = _deviceInfo.value.copy(
                gyroX = event.values.getOrElse(0) { 0f },
                gyroY = event.values.getOrElse(1) { 0f },
                gyroZ = event.values.getOrElse(2) { 0f }
            )
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start() {
        inputManager.registerInputDeviceListener(this, mainHandler)
        scanControllers()
    }

    fun stop() {
        inputManager.unregisterInputDeviceListener(this)
        releaseControllerResources()
    }

    override fun onInputDeviceAdded(deviceId: Int) = scanControllers()
    override fun onInputDeviceRemoved(deviceId: Int) = scanControllers()
    override fun onInputDeviceChanged(deviceId: Int) = scanControllers()

    @SuppressLint("MissingPermission")
    fun scanControllers() {
        val btDevices = runCatching {
            bluetoothManager?.adapter?.bondedDevices?.filter { isDualSenseBluetoothDevice(it) }
                ?: emptyList()
        }.getOrDefault(emptyList())
        _pairedDualSenseDevices.value = btDevices

        val inputDevice = findDualSenseInputDevice()
        if (inputDevice == null) {
            releaseControllerResources()
            val fallbackBt = btDevices.firstOrNull()
            _deviceInfo.value = DualSenseDeviceInfo(
                isConnected = false,
                name = fallbackBt?.let { "${it.name} (спарен, не активен)" } ?: "DualSense не найден",
                bluetoothDevice = fallbackBt,
                bluetoothAddress = fallbackBt?.address ?: "—"
            )
            return
        }

        if (activeInputDevice?.id != inputDevice.id) {
            releaseControllerResources()
            activeInputDevice = inputDevice
            attachLightsAndSensors(inputDevice)
        }

        val batteryState = inputDevice.batteryState
        val batteryPct = if (batteryState.isPresent && batteryState.capacity >= 0f) {
            (batteryState.capacity * 100f).toInt().coerceIn(0, 100)
        } else {
            null
        }

        val batteryStatusStr = when (batteryState.status) {
            android.hardware.BatteryState.STATUS_CHARGING -> "Заряжается"
            android.hardware.BatteryState.STATUS_FULL -> "Заряжен"
            android.hardware.BatteryState.STATUS_DISCHARGING -> "От батареи"
            else -> "—"
        }

        val matchedBt = btDevices.firstOrNull()
        val vibIds = runCatching { inputDevice.vibratorManager.vibratorIds }.getOrDefault(intArrayOf())

        _deviceInfo.value = _deviceInfo.value.copy(
            inputDeviceId = inputDevice.id,
            name = inputDevice.name ?: "DualSense Wireless Controller",
            vendorId = inputDevice.vendorId,
            productId = inputDevice.productId,
            isConnected = true,
            hasRgbLight = rgbLight != null,
            vibratorCount = vibIds.size,
            hasGyro = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null,
            batteryPercent = batteryPct,
            batteryStatus = batteryStatusStr,
            bluetoothDevice = matchedBt,
            bluetoothAddress = matchedBt?.address ?: "—"
        )
    }

    private fun findDualSenseInputDevice(): InputDevice? {
        val ids = inputManager.inputDeviceIds
        for (id in ids) {
            val dev = inputManager.getInputDevice(id) ?: continue
            val isSonyDualSense = dev.vendorId == DualSenseProtocol.SONY_VENDOR_ID &&
                (dev.productId == DualSenseProtocol.DUALSENSE_PRODUCT_ID ||
                    dev.productId == DualSenseProtocol.DUALSENSE_EDGE_PRODUCT_ID)
            val nameMatches = dev.name?.contains("DualSense", ignoreCase = true) == true
            val isGamepad = (dev.sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (dev.sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
            if ((isSonyDualSense || nameMatches) && isGamepad) {
                return dev
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private fun isDualSenseBluetoothDevice(device: BluetoothDevice): Boolean {
        val name = runCatching { device.name }.getOrNull().orEmpty()
        return name.contains("DualSense", ignoreCase = true) ||
            name.contains("Wireless Controller", ignoreCase = true) ||
            name.contains("PS5", ignoreCase = true)
    }

    private fun attachLightsAndSensors(inputDevice: InputDevice) {
        // Detect if RGB light exists, but DO NOT hold a persistent LightsSession open!
        // Holding an open LightsSession causes Android InputManagerService to send a reset 0x31
        // packet via hid-playstation the instant our Activity minimizes!
        runCatching {
            val lm = inputDevice.lightsManager
            rgbLight = lm.lights.firstOrNull { it.hasRgbControl() } ?: lm.lights.firstOrNull()
        }
        // Only register high-rate gyroscope while UI is visible!
        // Holding an active SENSOR_DELAY_GAME listener in background triggers OriginOS power freezer!
        if (foregroundActive) {
            registerGyroOnly(inputDevice)
        }
    }

    private fun registerGyroOnly(inputDevice: InputDevice) {
        runCatching {
            val sm = inputDevice.sensorManager
            val gyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            if (gyro != null) {
                sensorManager?.unregisterListener(gyroListener)
                sensorManager = sm
                sm.registerListener(gyroListener, gyro, SensorManager.SENSOR_DELAY_GAME)
            }
        }
    }

    private fun unregisterGyroOnly() {
        runCatching { sensorManager?.unregisterListener(gyroListener) }
    }

    /**
     * Called by MainActivity.onResume(true) / onPause(false).
     * Unregisters DualSense IMU sensor & releases LightsSession on minimize so OriginOS
     * never freezes DSX for background sensor usage and hid-playstation never resets RGB/triggers!
     */
    fun setForegroundActive(active: Boolean) {
        foregroundActive = active
        if (active) {
            activeInputDevice?.let { registerGyroOnly(it) }
        } else {
            unregisterGyroOnly()
            releaseLightsSession()
        }
    }

    fun releaseLightsSession() {
        runCatching { lightsSession?.close() }
        lightsSession = null
    }

    private fun releaseControllerResources() {
        releaseLightsSession()
        rgbLight = null
        runCatching { sensorManager?.unregisterListener(gyroListener) }
        sensorManager = null
        activeInputDevice = null
    }

    /**
     * Native Android 12+ RGB Lightbar control (fallback only when direct 0x31 HID is unavailable).
     */
    fun setNativeLightbarRgb(red: Int, green: Int, blue: Int): Boolean {
        val dev = activeInputDevice ?: return false
        val light = rgbLight ?: return false
        return runCatching {
            val session = lightsSession ?: dev.lightsManager.openSession().also { lightsSession = it }
            val color = Color.rgb(red.coerceIn(0, 255), green.coerceIn(0, 255), blue.coerceIn(0, 255))
            val state = LightState.Builder().setColor(color).build()
            val request = LightsRequest.Builder()
                .addLight(light, state)
                .build()
            session.requestLights(request)
            true
        }.getOrDefault(false)
    }

    /**
     * Native Android 12+ dual-motor rumble over Bluetooth (no root required).
     */
    fun pulseRumble(leftStrength: Int, rightStrength: Int, durationMs: Long = 120L): Boolean {
        val dev = activeInputDevice ?: return false
        val vm = dev.vibratorManager
        val ids = vm.vibratorIds
        if (ids.isEmpty()) return false

        val leftAmp = leftStrength.coerceIn(0, 255)
        val rightAmp = rightStrength.coerceIn(0, 255)
        if (leftAmp == 0 && rightAmp == 0) {
            runCatching { vm.cancel() }
            return true
        }

        return runCatching {
            val parallel = CombinedVibration.startParallel()
            if (ids.size >= 2) {
                if (leftAmp > 0) {
                    parallel.addVibrator(ids[0], VibrationEffect.createOneShot(durationMs, leftAmp))
                }
                if (rightAmp > 0) {
                    parallel.addVibrator(ids[1], VibrationEffect.createOneShot(durationMs, rightAmp))
                }
            } else {
                val maxAmp = maxOf(leftAmp, rightAmp).coerceIn(1, 255)
                parallel.addVibrator(ids[0], VibrationEffect.createOneShot(durationMs, maxAmp))
            }
            vm.vibrate(parallel.combine())
            true
        }.getOrDefault(false)
    }

    fun stopRumble() {
        runCatching { activeInputDevice?.vibratorManager?.cancel() }
    }
}
