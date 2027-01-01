package com.dsx.android.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.dsx.android.data.DsxRuntime
import com.dsx.android.game.GameProfileEngine

/**
 * Lightweight Android AccessibilityService that observes:
 *  1) Foreground app package changes (auto-activates Tomb Raider 2013 profile!)
 *  2) Live DualSense button events (D-Pad where delivered, Create weapon cycle, L1 Survival Instinct,
 *     Triangle Ice Axe, Circle Dodge, R2 dynamic weapon recoil!)
 *
 * ALWAYS returns false from onKeyEvent() so the game receives 100% of inputs untouched!
 */
class DsxGameEngineService : AccessibilityService() {

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        /**
         * Reads Android's actual Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES so the UI status
         * accurately reflects whether OriginOS disabled or kept DSX Game Engine enabled.
         */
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

    private var loggedFirstKey = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
        DsxRuntime.init(applicationContext)
        GameProfileEngine.attachContext(applicationContext)

        // Programmatically guarantee FLAG_REQUEST_FILTER_KEY_EVENTS is active on Android 14/15/16 + OriginOS!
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

        // AccessibilityService is exempt from Android 14+ background FGS launch restrictions!
        DsxForegroundService.ensureRunning(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            val pkg = event.packageName?.toString()
                ?: rootInActiveWindow?.packageName?.toString()
                ?: return
            if (pkg != packageName && !pkg.startsWith("com.android.systemui")) {
                GameProfileEngine.onForegroundAppChanged(pkg)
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
        GameProfileEngine.setAccessibilityEnabled(false)
        DsxRuntime.shizukuBridge.log("⚠ DSX Game Engine (Accessibility) отключён системой/OriginOS")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isConnected = false
        GameProfileEngine.setAccessibilityEnabled(false)
        super.onDestroy()
    }
}
