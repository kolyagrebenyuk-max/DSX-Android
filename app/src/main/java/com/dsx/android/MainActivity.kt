package com.dsx.android

import android.Manifest
import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import com.dsx.android.controller.BluetoothAudioHub
import com.dsx.android.data.DsxRuntime
import com.dsx.android.data.OnboardingPrefs
import com.dsx.android.game.GameProfileEngine
import com.dsx.android.service.DsxForegroundService
import com.dsx.android.service.DsxGameEngineService
import com.dsx.android.ui.DsxMainScreen
import com.dsx.android.ui.theme.DsxTheme
import kotlin.math.abs

class MainActivity : ComponentActivity() {

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        DsxRuntime.controllerManager.scanControllers()
        DsxRuntime.shizukuBridge.bindBluetoothHidHostProxy()
        DsxForegroundService.ensureRunning(this)
    }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            DsxForegroundService.startAudioHaptics(this, result.resultCode, data)
        } else {
            DsxRuntime.shizukuBridge.log("Пользователь отменил захват аудио для Audio-to-Rumble")
        }
    }

    private val hudVisionProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            DsxForegroundService.startHudVision(this, result.resultCode, data)
        } else {
            DsxRuntime.shizukuBridge.log("Пользователь отменил захват экрана для HUD Vision")
        }
    }

    private val audioFilePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            BluetoothAudioHub.playAudioFile(this, uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DsxRuntime.init(applicationContext)
        if (OnboardingPrefs.isCompleted(this)) {
            requestRequiredPermissions()
        }

        setContent {
            DsxTheme {
                DsxMainScreen(
                    onRequestPermissions = { requestRequiredPermissions() },
                    onRequestAudioHaptics = { launchAudioHapticsConsent() },
                    onRequestHudVision = { launchHudVisionConsent() },
                    onPickAudioFile = { audioFilePickerLauncher.launch(arrayOf("audio/*")) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        DsxRuntime.controllerManager.setForegroundActive(true)
        DsxRuntime.controllerManager.scanControllers()
        DsxRuntime.shizukuBridge.refreshShizukuState()
        DsxGameEngineService.syncAccessibilityState(this)
        DsxForegroundService.ensureRunning(this)
    }

    override fun onPause() {
        super.onPause()
        // CRITICAL: Unregister high-rate IMU gyro sensor AND close any LightsSession on minimize
        // so OriginOS never freezes DSX for background sensors and hid-playstation doesn't send a reset!
        // Also DO NOT call startBackground() here — it would downgrade an active MediaProjection!
        DsxRuntime.controllerManager.setForegroundActive(false)
    }

    private fun isGamepadSource(source: Int): Boolean {
        return (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            (source and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val device = event.device
        val fromGamepad = isGamepadSource(event.source) ||
            (device != null && isGamepadSource(device.sources))

        if (fromGamepad) {
            val pressed = event.action == KeyEvent.ACTION_DOWN
            if (event.repeatCount == 0 && (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP)) {
                GameProfileEngine.onGamepadKeyEvent(event.keyCode, pressed)
            }
            val handled = when (event.keyCode) {
                KeyEvent.KEYCODE_BUTTON_A -> {
                    DsxRuntime.updateGamepadInput { it.copy(cross = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_B -> {
                    DsxRuntime.updateGamepadInput { it.copy(circle = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_X -> {
                    DsxRuntime.updateGamepadInput { it.copy(square = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_Y -> {
                    DsxRuntime.updateGamepadInput { it.copy(triangle = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_L1 -> {
                    DsxRuntime.updateGamepadInput { it.copy(l1 = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_R1 -> {
                    DsxRuntime.updateGamepadInput { it.copy(r1 = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_L2 -> {
                    DsxRuntime.updateGamepadInput {
                        it.copy(
                            l2 = if (pressed) maxOf(it.l2, 1f) else if (it.l2 >= 0.99f) 0f else it.l2,
                            lastKeyCode = event.keyCode
                        )
                    }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_R2 -> {
                    DsxRuntime.updateGamepadInput {
                        it.copy(
                            r2 = if (pressed) maxOf(it.r2, 1f) else if (it.r2 >= 0.99f) 0f else it.r2,
                            lastKeyCode = event.keyCode
                        )
                    }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_THUMBL -> {
                    DsxRuntime.updateGamepadInput { it.copy(l3 = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_THUMBR -> {
                    DsxRuntime.updateGamepadInput { it.copy(r3 = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_SELECT -> {
                    DsxRuntime.updateGamepadInput { it.copy(create = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_START -> {
                    DsxRuntime.updateGamepadInput { it.copy(options = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_MODE -> {
                    DsxRuntime.updateGamepadInput { it.copy(psButton = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    DsxRuntime.updateGamepadInput { it.copy(dpadUp = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    DsxRuntime.updateGamepadInput { it.copy(dpadDown = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    DsxRuntime.updateGamepadInput { it.copy(dpadLeft = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    DsxRuntime.updateGamepadInput { it.copy(dpadRight = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                KeyEvent.KEYCODE_BUTTON_1,
                KeyEvent.KEYCODE_BUTTON_14,
                KeyEvent.KEYCODE_BUTTON_C -> {
                    DsxRuntime.updateGamepadInput { it.copy(touchpadClick = pressed, lastKeyCode = event.keyCode) }
                    true
                }
                else -> false
            }
            if (handled) return true
        }

        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (isGamepadSource(event.source) && event.action == MotionEvent.ACTION_MOVE) {
            val lx = deadzoneTiny(event.getAxisValue(MotionEvent.AXIS_X))
            val ly = deadzoneTiny(event.getAxisValue(MotionEvent.AXIS_Y))

            val rawZ = event.getAxisValue(MotionEvent.AXIS_Z)
            val rawRz = event.getAxisValue(MotionEvent.AXIS_RZ)
            val rawRx = event.getAxisValue(MotionEvent.AXIS_RX)
            val rawRy = event.getAxisValue(MotionEvent.AXIS_RY)

            val rx = deadzoneTiny(if (abs(rawZ) > 0.001f || abs(rawRx) < 0.001f) rawZ else rawRx)
            val ry = deadzoneTiny(if (abs(rawRz) > 0.001f || abs(rawRy) < 0.001f) rawRz else rawRy)

            val l2 = maxOf(
                event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
                event.getAxisValue(MotionEvent.AXIS_BRAKE)
            ).coerceIn(0f, 1f)
            val r2 = maxOf(
                event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
                event.getAxisValue(MotionEvent.AXIS_GAS)
            ).coerceIn(0f, 1f)

            val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)

            // Also notify GameProfileEngine when D-Pad hat switches inside the app for live weapon preview!
            val prevInput = DsxRuntime.gamepadInput.value
            if (hatY < -0.5f && !prevInput.dpadUp) GameProfileEngine.onGamepadKeyEvent(KeyEvent.KEYCODE_DPAD_UP, true)
            if (hatY > 0.5f && !prevInput.dpadDown) GameProfileEngine.onGamepadKeyEvent(KeyEvent.KEYCODE_DPAD_DOWN, true)
            if (hatX < -0.5f && !prevInput.dpadLeft) GameProfileEngine.onGamepadKeyEvent(KeyEvent.KEYCODE_DPAD_LEFT, true)
            if (hatX > 0.5f && !prevInput.dpadRight) GameProfileEngine.onGamepadKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, true)

            DsxRuntime.updateGamepadInput {
                it.copy(
                    leftStickX = lx,
                    leftStickY = ly,
                    rightStickX = rx,
                    rightStickY = ry,
                    l2 = l2,
                    r2 = r2,
                    dpadLeft = hatX < -0.5f,
                    dpadRight = hatX > 0.5f,
                    dpadUp = hatY < -0.5f,
                    dpadDown = hatY > 0.5f
                )
            }
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun deadzoneTiny(v: Float): Float = if (abs(v) < 0.004f) 0f else v.coerceIn(-1f, 1f)

    private fun requestRequiredPermissions() {
        val perms = mutableListOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.RECORD_AUDIO
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionsLauncher.launch(perms.toTypedArray())
    }

    private fun launchAudioHapticsConsent() {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    private fun launchHudVisionConsent() {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        hudVisionProjectionLauncher.launch(mpm.createScreenCaptureIntent())
    }
}
