package com.dsx.android.service

import android.accessibilityservice.AccessibilityService
import android.view.InputDevice
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.dsx.android.data.DsxRuntime
import com.dsx.android.game.GameProfileEngine

/**
 * Lightweight Android AccessibilityService that observes:
 *  1) Foreground app package changes (auto-activates Tomb Raider 2013 profile!)
 *  2) Live DualSense button events (D-Pad weapon switching, L1 Survival Instinct,
 *     Triangle Ice Axe, Circle Dodge, R2 dynamic weapon recoil!)
 *
 * ALWAYS returns false from onKeyEvent() so the game receives 100% of inputs untouched!
 */
class DsxGameEngineService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        DsxRuntime.init(applicationContext)
        GameProfileEngine.attachContext(applicationContext)
        GameProfileEngine.setAccessibilityEnabled(true)
        DsxRuntime.shizukuBridge.log("DSX Game Engine (Accessibility) подключён")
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

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val isGamepad = (event.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            (event.source and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD ||
            (event.device != null && (
                (event.device.sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                    (event.device.sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                ))

        if (isGamepad && event.repeatCount == 0) {
            val isDown = event.action == KeyEvent.ACTION_DOWN
            if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
                GameProfileEngine.onGamepadKeyEvent(event.keyCode, isDown)
            }
        }
        // NEVER consume the event — let the game receive every button normally!
        return false
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        GameProfileEngine.setAccessibilityEnabled(false)
        super.onDestroy()
    }
}
