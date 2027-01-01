package com.dsx.android.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.InputDevice
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.dsx.android.data.DsxRuntime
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
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight Android AccessibilityService that powers:
 *  1) Foreground app package changes (auto-activates Tomb Raider 2013 profile!)
 *  2) Live DualSense digital button events (L1 Survival Instinct, Triangle Ice Axe,
 *     Circle Dodge, R2 dynamic weapon recoil, optional Create weapon cycle)
 *  3) Real-time Tomb Raider (2013) HUD Vision D-Pad weapon tracker via takeScreenshot()
 *     when Android hides D-Pad MotionEvents (AXIS_HAT_X/Y) inside fullscreen games!
 *
 * ALWAYS returns false from onKeyEvent() so the game receives 100% of inputs untouched!
 */
class DsxGameEngineService : AccessibilityService() {

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        @Volatile
        private var currentVisiblePackage: String = ""

        fun isEnabledInSettings(context: Context): Boolean {
            val expected = ComponentName(context, DsxGameEngineService::class.java).flattenToString()
            val expectedShort = ComponentName(context, DsxGameEngineService::class.java).flattenToShortString()
            val enabled = runCatching {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                )
            }.getOrNull().orEmpty()
            return enabled.split(':').any { entry ->
                entry.equals(expected, ignoreCase = true) ||
                    entry.equals(expectedShort, ignoreCase = true) ||
                    entry.contains("DsxGameEngineService", ignoreCase = true)
            }
        }

        fun syncAccessibilityState(context: Context) {
            val active = isConnected || isEnabledInSettings(context)
            GameProfileEngine.setAccessibilityEnabled(active)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val visionExecutor = Executors.newSingleThreadExecutor()
    private val screenshotInFlight = AtomicBoolean(false)
    private var hudVisionJob: Job? = null
    private var loggedFirstKey = false
    private var loggedNoScreenshotPermission = false
    private var loggedVisionActive = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
        loggedNoScreenshotPermission = false
        loggedVisionActive = false
        DsxRuntime.init(applicationContext)
        GameProfileEngine.attachContext(applicationContext)

        runCatching {
            val info = serviceInfo
            if (info != null) {
                info.flags = info.flags or
                    AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                serviceInfo = info
                DsxRuntime.shizukuBridge.log(
                    "DSX Game Engine (Accessibility) подключён (flags=0x${info.flags.toString(16)})"
                )
            } else {
                DsxRuntime.shizukuBridge.log("DSX Game Engine (Accessibility) подключён")
            }
        }

        GameProfileEngine.setAccessibilityEnabled(true)
        DsxForegroundService.ensureRunning(applicationContext)
        startHudVisionLoop()
    }

    /**
     * Engine #2: Lightweight 2.6 FPS Tomb Raider HUD Vision loop.
     * Runs ONLY while Tomb Raider profile is active, DSX is minimized, screen is in landscape,
     * and Engine #1 (BT getReport) isn't already supplying hardware D-Pad reports!
     */
    private fun startHudVisionLoop() {
        if (hudVisionJob?.isActive == true) return
        hudVisionJob = scope.launch {
            while (isActive) {
                delay(380)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) continue

                val st = GameProfileEngine.state.value
                val isTombRaider = st.activeGame?.id == "tomb_raider_2013"
                if (!isTombRaider || !st.hudVisionEnabled || st.btInputPollActive) continue

                // Skip while DSX itself is in the foreground (MainActivity already reads D-Pad natively)
                if (currentVisiblePackage == packageName) continue

                // Only scan while device is in landscape (gameplay!)
                val metrics = resources.displayMetrics
                if (metrics.widthPixels <= metrics.heightPixels) continue

                if (!screenshotInFlight.compareAndSet(false, true)) continue

                runCatching {
                    takeScreenshot(
                        Display.DEFAULT_DISPLAY,
                        visionExecutor,
                        object : TakeScreenshotCallback {
                            override fun onSuccess(result: ScreenshotResult) {
                                try {
                                    if (!loggedVisionActive) {
                                        loggedVisionActive = true
                                        GameProfileEngine.setDpadTrackerStatus("HUD Vision ✓")
                                        DsxRuntime.shizukuBridge.log("HUD Vision активен: авто-отслеживание крестовины Tomb Raider!")
                                    }
                                    val hwBuf = result.hardwareBuffer
                                    val colorSpace = result.colorSpace
                                    val bitmap = try {
                                        Bitmap.wrapHardwareBuffer(hwBuf, colorSpace)
                                    } finally {
                                        runCatching { hwBuf.close() }
                                    }
                                    if (bitmap != null) {
                                        try {
                                            val detected = TombRaiderHudDetector.detectWeaponId(bitmap)
                                            if (detected != null) {
                                                GameProfileEngine.onHudDetectedWeapon(detected)
                                            }
                                        } finally {
                                            bitmap.recycle()
                                        }
                                    }
                                } catch (_: Throwable) {
                                } finally {
                                    screenshotInFlight.set(false)
                                }
                            }

                            override fun onFailure(errorCode: Int) {
                                screenshotInFlight.set(false)
                                if (errorCode == ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS) {
                                    GameProfileEngine.setDpadTrackerStatus("Перевключи Движок в Спец. возм.")
                                    if (!loggedNoScreenshotPermission) {
                                        loggedNoScreenshotPermission = true
                                        DsxRuntime.shizukuBridge.log(
                                            "⚠ Для HUD Vision выключи и снова включи «DSX Game Engine» в Спец. возможностях (1 раз после обновления)"
                                        )
                                    }
                                }
                            }
                        }
                    )
                }.onFailure {
                    screenshotInFlight.set(false)
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            val pkg = event.packageName?.toString()
                ?: rootInActiveWindow?.packageName?.toString()
                ?: return
            if (!pkg.startsWith("com.android.systemui")) {
                currentVisiblePackage = pkg
                if (pkg != packageName) {
                    GameProfileEngine.onForegroundAppChanged(pkg)
                }
            }
        }
    }

    private fun isGamepadKeyOrSource(event: KeyEvent): Boolean {
        if (KeyEvent.isGamepadButton(event.keyCode)) return true
        val isDpadKey = event.keyCode == KeyEvent.KEYCODE_DPAD_UP ||
            event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
            event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
            event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        if (isDpadKey) return true

        val src = event.source
        if ((src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            (src and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD
        ) return true

        val devSources = event.device?.sources ?: 0
        return (devSources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (devSources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (isGamepadKeyOrSource(event) && event.repeatCount == 0) {
            val isDown = event.action == KeyEvent.ACTION_DOWN
            if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
                if (isDown && !loggedFirstKey) {
                    loggedFirstKey = true
                    val name = KeyEvent.keyCodeToString(event.keyCode)
                    DsxRuntime.shizukuBridge.log("Фоновый перехват геймпада работает! Первая кнопка: $name")
                }
                GameProfileEngine.onGamepadKeyEvent(event.keyCode, isDown)
            }
        }
        // NEVER consume the event — let the game receive every button normally!
        return false
    }

    override fun onInterrupt() {
        DsxRuntime.shizukuBridge.log("DSX Game Engine (Accessibility) прерван системой")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        isConnected = false
        hudVisionJob?.cancel()
        hudVisionJob = null
        GameProfileEngine.setAccessibilityEnabled(false)
        DsxRuntime.shizukuBridge.log("⚠ DSX Game Engine (Accessibility) отключён системой/OriginOS")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isConnected = false
        hudVisionJob?.cancel()
        scope.cancel()
        visionExecutor.shutdownNow()
        GameProfileEngine.setAccessibilityEnabled(false)
        super.onDestroy()
    }
}
