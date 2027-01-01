package com.dsx.android.controller

/**
 * Full real-time input snapshot of every DualSense button, stick, trigger, and D-pad axis
 * for the live DualSense hardware tester.
 */
data class GamepadInputState(
    val leftStickX: Float = 0f,
    val leftStickY: Float = 0f,
    val rightStickX: Float = 0f,
    val rightStickY: Float = 0f,
    val l2: Float = 0f,
    val r2: Float = 0f,
    val l1: Boolean = false,
    val r1: Boolean = false,
    val l3: Boolean = false,
    val r3: Boolean = false,
    val cross: Boolean = false,
    val circle: Boolean = false,
    val square: Boolean = false,
    val triangle: Boolean = false,
    val dpadUp: Boolean = false,
    val dpadDown: Boolean = false,
    val dpadLeft: Boolean = false,
    val dpadRight: Boolean = false,
    val create: Boolean = false,
    val options: Boolean = false,
    val psButton: Boolean = false,
    val touchpadClick: Boolean = false,
    val lastKeyCode: Int = 0
) {
    fun activeButtonsLabel(): String {
        val list = buildList {
            if (cross) add("✕")
            if (circle) add("○")
            if (square) add("□")
            if (triangle) add("△")
            if (dpadUp) add("↑")
            if (dpadDown) add("↓")
            if (dpadLeft) add("←")
            if (dpadRight) add("→")
            if (l1) add("L1")
            if (r1) add("R1")
            if (l2 > 0.05f) add("L2:${(l2 * 100).toInt()}%")
            if (r2 > 0.05f) add("R2:${(r2 * 100).toInt()}%")
            if (l3) add("L3")
            if (r3) add("R3")
            if (create) add("Create")
            if (options) add("Options")
            if (psButton) add("PS")
            if (touchpadClick) add("Touchpad")
        }
        return if (list.isEmpty()) "Нажми любую кнопку или сдвинь стик" else list.joinToString("  •  ")
    }
}
