package com.dsx.android.controller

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
import kotlin.random.Random

enum class HapticDriverMode(val titleRu: String, val descRu: String) {
    HD_BT_0X31("HD 0x31 (Улучшенный)", "Прямой HD-режим актуаторов DualSense (valid_flag2 = 0x04)"),
    PS5_WAVE_0X32("PS5 3кГц Волна (0x32)", "Экспериментальная 3 кГц стерео-аудиоволна прямо в HD-актуаторы"),
    CLASSIC_BT_0X31("Классик 0x31", "Глубокий тяжёлый rumble через Bluetooth HID 0x31"),
    ANDROID_NATIVE("Android API", "Стандартный Android VibratorManager")
}

enum class AudioHapticPreset(
    val titleRu: String,
    val bassGain: Float,
    val highGain: Float,
    val transientBoost: Float
) {
    SHOOTER("Шутер", 2.5f, 2.6f, 2.3f),
    MUSIC("Музыка / Бас", 3.2f, 1.4f, 1.2f),
    RACING("Гонки", 2.7f, 1.8f, 1.9f),
    DETAILED_HD("Тонкий HD", 1.8f, 2.5f, 2.8f)
}

enum class HdHapticPattern(val titleRu: String, val descRu: String) {
    TAPTIC_CLICKS("Микро-клики HD", "5 чётких щелчков (Taptic)"),
    HEARTBEAT("Сердцебиение", "Двойной мягкий пульс lub-dub"),
    RIFLE_BURST("Очередь автомата", "6 быстрых резких выстрелов"),
    SNIPER_SHOT("Снайперка", "Жёсткий удар и резкая отдача"),
    EXPLOSION("Взрыв + волна", "Пик + затухающий суб-бас"),
    ENGINE_REV("Мотор спорткара", "Разгон оборотов + переключение"),
    RAIN_DROPS("Капли дождя", "Мелкая HD-текстура капель"),
    THUNDER("Гроза / Гром", "Раскатистая волна низких частот")
}

/**
 * Plays high-definition sculpted haptic waveforms directly on DualSense voice-coil actuators
 * using fast 15-25 ms Bluetooth 0x31 frames (with Improved Rumble Emulation).
 */
object HdHapticsEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private val _playingPattern = MutableStateFlow<HdHapticPattern?>(null)
    val playingPattern: StateFlow<HdHapticPattern?> = _playingPattern.asStateFlow()

    fun playPattern(pattern: HdHapticPattern) {
        stopPattern()
        _playingPattern.value = pattern
        DsxRuntime.shizukuBridge.log("HD-тест: ${pattern.titleRu}")

        activeJob = scope.launch {
            try {
                when (pattern) {
                    HdHapticPattern.TAPTIC_CLICKS -> {
                        repeat(5) {
                            pulse(0, 210, 24)
                            pulse(0, 0, 140)
                        }
                    }

                    HdHapticPattern.HEARTBEAT -> {
                        repeat(3) {
                            // Lub
                            ramp(leftStart = 40, leftEnd = 185, rightStart = 20, rightEnd = 65, steps = 4, stepMs = 20)
                            ramp(leftStart = 185, leftEnd = 0, rightStart = 65, rightEnd = 0, steps = 4, stepMs = 20)
                            delay(95)
                            // Dub
                            ramp(leftStart = 30, leftEnd = 135, rightStart = 35, rightEnd = 90, steps = 3, stepMs = 18)
                            ramp(leftStart = 135, leftEnd = 0, rightStart = 90, rightEnd = 0, steps = 3, stepMs = 18)
                            delay(420)
                        }
                    }

                    HdHapticPattern.RIFLE_BURST -> {
                        repeat(6) {
                            pulse(140, 255, 28)
                            pulse(30, 0, 58)
                        }
                    }

                    HdHapticPattern.SNIPER_SHOT -> {
                        pulse(255, 255, 45)
                        ramp(leftStart = 240, leftEnd = 0, rightStart = 180, rightEnd = 0, steps = 10, stepMs = 22)
                    }

                    HdHapticPattern.EXPLOSION -> {
                        pulse(255, 255, 65)
                        ramp(leftStart = 255, leftEnd = 160, rightStart = 210, rightEnd = 40, steps = 8, stepMs = 25)
                        ramp(leftStart = 160, leftEnd = 0, rightStart = 40, rightEnd = 0, steps = 16, stepMs = 30)
                    }

                    HdHapticPattern.ENGINE_REV -> {
                        // Gear 1 rev up
                        for (i in 0..22) {
                            if (!isActive) break
                            val t = i / 22f
                            val wave = (sin(i * 1.4) * 0.25 + 0.75).toFloat()
                            val left = ((45 + 150 * t) * wave).toInt()
                            val right = ((25 + 190 * t) * wave).toInt()
                            pulse(left, right, 28)
                        }
                        // Crisp gear shift kick!
                        pulse(0, 0, 40)
                        pulse(240, 255, 40)
                        pulse(0, 0, 30)
                        // Gear 2 rev down
                        ramp(leftStart = 175, leftEnd = 35, rightStart = 150, rightEnd = 0, steps = 14, stepMs = 28)
                    }

                    HdHapticPattern.RAIN_DROPS -> {
                        repeat(24) {
                            if (!isActive) return@repeat
                            val dropAmp = Random.nextInt(55, 165)
                            val softBass = if (Random.nextFloat() < 0.25f) Random.nextInt(30, 80) else 0
                            pulse(softBass, dropAmp, Random.nextLong(16, 28))
                            pulse(0, 0, Random.nextLong(35, 115))
                        }
                    }

                    HdHapticPattern.THUNDER -> {
                        for (i in 0..42) {
                            if (!isActive) break
                            val env = sin((i / 42f) * PI).toFloat()
                            val rumbleNoise = Random.nextFloat() * 0.45f + 0.55f
                            val left = (255 * env * rumbleNoise).toInt()
                            val right = (130 * env * Random.nextFloat()).toInt()
                            pulse(left, right, 32)
                        }
                    }
                }
            } finally {
                DsxRuntime.sendHdRumbleFrame(0, 0)
                _playingPattern.value = null
            }
        }
    }

    fun stopPattern() {
        activeJob?.cancel()
        activeJob = null
        _playingPattern.value = null
        DsxRuntime.sendHdRumbleFrame(0, 0)
    }

    private suspend fun pulse(left: Int, right: Int, durationMs: Long) {
        DsxRuntime.sendHdRumbleFrame(left, right)
        delay(durationMs)
    }

    private suspend fun ramp(
        leftStart: Int,
        leftEnd: Int,
        rightStart: Int,
        rightEnd: Int,
        steps: Int,
        stepMs: Long
    ) {
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val l = (leftStart + (leftEnd - leftStart) * t).toInt()
            val r = (rightStart + (rightEnd - rightStart) * t).toInt()
            DsxRuntime.sendHdRumbleFrame(l, r)
            delay(stepMs)
        }
    }
}
