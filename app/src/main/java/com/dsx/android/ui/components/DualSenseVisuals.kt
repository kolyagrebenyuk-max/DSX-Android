package com.dsx.android.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dsx.android.R
import com.dsx.android.controller.GamepadInputState
import com.dsx.android.data.LightbarAnimationMode
import com.dsx.android.protocol.MuteLedMode
import com.dsx.android.protocol.TriggerConfig
import com.dsx.android.protocol.TriggerMode
import com.dsx.android.ui.theme.Ps5BlueBright
import com.dsx.android.ui.theme.Ps5GlassBorder
import com.dsx.android.ui.theme.Ps5GlowCyan
import com.dsx.android.ui.theme.Ps5TextPrimary
import com.dsx.android.ui.theme.Ps5TextSecondary
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Photorealistic Sony PS5 DualSense studio render (R.drawable.dualsense_base, 1024x727)
 * layered with pixel-aligned real-time interactive hardware testing overlays:
 *  - Dynamic glowing RGB Lightbar along the exact touchpad grooves
 *  - Live 5 Player LEDs & Orange Mute Bar
 *  - Real-time glowing press highlights on every button (△ ○ ✕ □, D-Pad, L1/R1, L2/R2, Create/Options/PS/Touchpad)
 *  - Real-time moving L3 / R3 thumbsticks + precision drift scopes & active buttons bar
 */
@Composable
fun DualSenseVisualizer(
    lightbarColor: Color,
    animationMode: LightbarAnimationMode,
    playerLedsMask: Int,
    muteLedMode: MuteLedMode = MuteLedMode.OFF,
    leftTrigger: TriggerConfig,
    rightTrigger: TriggerConfig,
    input: GamepadInputState,
    isConnected: Boolean,
    showFullTesterHud: Boolean = true,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "ds_anim")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    val displayColor = when (animationMode) {
        LightbarAnimationMode.RAINBOW -> Color.hsv((phase * 360f) % 360f, 0.95f, 1f)
        LightbarAnimationMode.BREATHING -> {
            val alpha = 0.25f + 0.75f * ((sin(phase * 2f * PI.toFloat()) + 1f) * 0.5f)
            lightbarColor.copy(alpha = alpha)
        }
        else -> lightbarColor
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth()
    ) {
        // Aspect ratio matches dualsense_base.png (1024 x 727 = 1.4085f) for exact pixel-locked overlays!
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .aspectRatio(1024f / 727f)
        ) {
            // 1. Ambient neon Lightbar aura behind the photorealistic DualSense
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            displayColor.copy(alpha = if (isConnected) 0.34f else 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.50f, h * 0.30f),
                        radius = w * 0.45f
                    ),
                    radius = w * 0.45f,
                    center = Offset(w * 0.50f, h * 0.30f)
                )
            }

            // 2. Photorealistic Sony PS5 DualSense transparent studio PNG
            Image(
                painter = painterResource(id = R.drawable.dualsense_base),
                contentDescription = "Sony PS5 DualSense",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )

            // 3. Pixel-aligned live interactive overlays (Lightbar, LEDs, Buttons, Triggers, Moving Sticks)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                fun px(fx: Float) = w * fx
                fun py(fy: Float) = h * fy

                // --- L2 & R2 sleek curved analog trigger fill bars right above L1/R1 ---
                val trigW = w * 0.125f
                val trigH = 5.5.dp.toPx()
                val l2HasMode = leftTrigger.mode != TriggerMode.OFF
                val r2HasMode = rightTrigger.mode != TriggerMode.OFF
                if (input.l2 > 0.02f || l2HasMode) {
                    val l2X = px(0.140f)
                    val l2Y = py(0.018f)
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.12f),
                        topLeft = Offset(l2X, l2Y),
                        size = Size(trigW, trigH),
                        cornerRadius = CornerRadius(4.dp.toPx())
                    )
                    val fillFrac = if (input.l2 > 0.02f) input.l2.coerceIn(0f, 1f) else 0.25f
                    drawRoundRect(
                        color = if (input.l2 > 0.02f) Ps5GlowCyan else Ps5GlowCyan.copy(alpha = 0.5f),
                        topLeft = Offset(l2X, l2Y),
                        size = Size(trigW * fillFrac, trigH),
                        cornerRadius = CornerRadius(4.dp.toPx())
                    )
                }
                if (input.r2 > 0.02f || r2HasMode) {
                    val r2X = px(0.860f) - trigW
                    val r2Y = py(0.018f)
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.12f),
                        topLeft = Offset(r2X, r2Y),
                        size = Size(trigW, trigH),
                        cornerRadius = CornerRadius(4.dp.toPx())
                    )
                    val fillFrac = if (input.r2 > 0.02f) input.r2.coerceIn(0f, 1f) else 0.25f
                    val fillW = trigW * fillFrac
                    drawRoundRect(
                        color = if (input.r2 > 0.02f) Ps5BlueBright else Ps5BlueBright.copy(alpha = 0.5f),
                        topLeft = Offset(r2X + trigW - fillW, r2Y),
                        size = Size(fillW, trigH),
                        cornerRadius = CornerRadius(4.dp.toPx())
                    )
                }

                // --- L1 & R1 Bumper press highlights ---
                if (input.l1) {
                    drawRoundRect(
                        color = Ps5GlowCyan.copy(alpha = 0.72f),
                        topLeft = Offset(px(0.145f), py(0.062f)),
                        size = Size(w * 0.115f, h * 0.036f),
                        cornerRadius = CornerRadius(8.dp.toPx())
                    )
                }
                if (input.r1) {
                    drawRoundRect(
                        color = Ps5BlueBright.copy(alpha = 0.72f),
                        topLeft = Offset(px(0.740f), py(0.062f)),
                        size = Size(w * 0.115f, h * 0.036f),
                        cornerRadius = CornerRadius(8.dp.toPx())
                    )
                }

                // --- Dynamic RGB Lightbar along the exact curved touchpad grooves ---
                val leftBar = Path().apply {
                    moveTo(px(0.305f), py(0.105f))
                    quadraticTo(px(0.318f), py(0.215f), px(0.332f), py(0.318f))
                }
                val rightBar = Path().apply {
                    moveTo(px(0.695f), py(0.105f))
                    quadraticTo(px(0.682f), py(0.215f), px(0.668f), py(0.318f))
                }
                // Soft outer neon bloom + crisp luminous core matching live RGB color
                drawPath(leftBar, displayColor.copy(alpha = 0.52f), style = Stroke(6.5.dp.toPx(), cap = StrokeCap.Round))
                drawPath(leftBar, displayColor, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round))
                drawPath(rightBar, displayColor.copy(alpha = 0.52f), style = Stroke(6.5.dp.toPx(), cap = StrokeCap.Round))
                drawPath(rightBar, displayColor, style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round))

                // --- Touchpad Click highlight ---
                if (input.touchpadClick) {
                    val tpPath = Path().apply {
                        moveTo(px(0.316f), py(0.088f))
                        lineTo(px(0.684f), py(0.088f))
                        lineTo(px(0.658f), py(0.352f))
                        lineTo(px(0.342f), py(0.352f))
                        close()
                    }
                    drawPath(tpPath, displayColor.copy(alpha = 0.35f))
                }

                // --- 5 Player LEDs along bottom touchpad rim (y = 0.370) ---
                val ledY = py(0.370f)
                val ledSpacing = w * 0.030f
                for (i in 0 until 5) {
                    val on = (playerLedsMask and (1 shl i)) != 0
                    val lx = px(0.500f) + (i - 2) * ledSpacing
                    if (on) {
                        drawCircle(Color.White.copy(alpha = 0.55f), 4.dp.toPx(), Offset(lx, ledY))
                        drawCircle(Color.White, 2.0.dp.toPx(), Offset(lx, ledY))
                    } else {
                        drawCircle(Color.Black.copy(alpha = 0.45f), 1.4.dp.toPx(), Offset(lx, ledY))
                    }
                }

                // --- Create & Options pill highlights ---
                if (input.create) {
                    drawButtonGlow(Offset(px(0.275f), py(0.165f)), w * 0.028f, Ps5GlowCyan)
                }
                if (input.options) {
                    drawButtonGlow(Offset(px(0.725f), py(0.165f)), w * 0.028f, Ps5GlowCyan)
                }

                // --- Split D-Pad press highlights (exact coordinates from grid) ---
                if (input.dpadUp) drawButtonGlow(Offset(px(0.200f), py(0.240f)), w * 0.034f, Ps5GlowCyan)
                if (input.dpadDown) drawButtonGlow(Offset(px(0.200f), py(0.382f)), w * 0.034f, Ps5GlowCyan)
                if (input.dpadLeft) drawButtonGlow(Offset(px(0.150f), py(0.312f)), w * 0.034f, Ps5GlowCyan)
                if (input.dpadRight) drawButtonGlow(Offset(px(0.249f), py(0.312f)), w * 0.034f, Ps5GlowCyan)

                // --- PlayStation Face Buttons press highlights (△ ○ ✕ □) ---
                if (input.triangle) drawButtonGlow(Offset(px(0.799f), py(0.212f)), w * 0.038f, Color(0xFF00E676))
                if (input.circle) drawButtonGlow(Offset(px(0.869f), py(0.311f)), w * 0.038f, Color(0xFFFF4D6D))
                if (input.cross) drawButtonGlow(Offset(px(0.799f), py(0.411f)), w * 0.038f, Color(0xFF29B6F6))
                if (input.square) drawButtonGlow(Offset(px(0.730f), py(0.311f)), w * 0.038f, Color(0xFFE040FB))

                // --- PS Logo button highlight ---
                if (input.psButton) {
                    drawButtonGlow(Offset(px(0.500f), py(0.495f)), w * 0.042f, Ps5BlueBright)
                }

                // --- Orange Mute LED Bar right below PS logo (0.500, 0.577) ---
                if (muteLedMode != MuteLedMode.OFF) {
                    val alpha = if (muteLedMode == MuteLedMode.PULSE) {
                        0.25f + 0.75f * ((sin(phase * 4f * PI.toFloat()) + 1f) * 0.5f)
                    } else 1f
                    val orange = Color(0xFFFF7A00).copy(alpha = alpha)
                    val mw = w * 0.046f
                    val mh = h * 0.014f
                    drawRoundRect(
                        color = orange.copy(alpha = alpha * 0.5f),
                        topLeft = Offset(px(0.500f) - mw * 0.6f, py(0.577f) - mh * 0.8f),
                        size = Size(mw * 1.2f, mh * 1.6f),
                        cornerRadius = CornerRadius(4.dp.toPx())
                    )
                    drawRoundRect(
                        color = orange,
                        topLeft = Offset(px(0.500f) - mw * 0.5f, py(0.577f) - mh * 0.5f),
                        size = Size(mw, mh),
                        cornerRadius = CornerRadius(3.dp.toPx())
                    )
                }

                // --- Live Moving Dual Thumbsticks (Left 0.348,0.501 / Right 0.654,0.501) ---
                drawLiveThumbstickOverlay(
                    wellCenter = Offset(px(0.348f), py(0.501f)),
                    wellRadius = w * 0.062f,
                    capRadius = w * 0.044f,
                    x = input.leftStickX,
                    y = input.leftStickY,
                    pressed = input.l3,
                    accent = Ps5GlowCyan
                )
                drawLiveThumbstickOverlay(
                    wellCenter = Offset(px(0.654f), py(0.501f)),
                    wellRadius = w * 0.062f,
                    capRadius = w * 0.044f,
                    x = input.rightStickX,
                    y = input.rightStickY,
                    pressed = input.r3,
                    accent = Ps5BlueBright
                )
            }
        }

        if (showFullTesterHud) {
            Spacer(Modifier.height(6.dp))

            // Active pressed buttons live readout pill
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.dp, Ps5GlassBorder, RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = input.activeButtonsLabel(),
                    color = if (input.activeButtonsLabel().startsWith("Нажми")) Ps5TextSecondary else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(8.dp))

            // Compact dual stick precision scopes + X/Y coordinates + L2/R2 %
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                StickTelemetryBox(
                    label = "L-STICK",
                    x = input.leftStickX,
                    y = input.leftStickY,
                    triggerLabel = "L2",
                    triggerValue = input.l2,
                    triggerMode = leftTrigger.mode.titleRu,
                    accent = Ps5GlowCyan,
                    modifier = Modifier.weight(1f)
                )
                StickTelemetryBox(
                    label = "R-STICK",
                    x = input.rightStickX,
                    y = input.rightStickY,
                    triggerLabel = "R2",
                    triggerValue = input.r2,
                    triggerMode = rightTrigger.mode.titleRu,
                    accent = Ps5BlueBright,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun DrawScope.drawButtonGlow(center: Offset, radius: Float, color: Color) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = 0.78f), color.copy(alpha = 0.25f), Color.Transparent),
            center = center,
            radius = radius * 1.45f
        ),
        radius = radius * 1.45f,
        center = center
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.90f),
        radius = radius * 0.85f,
        center = center,
        style = Stroke(width = 1.8.dp.toPx())
    )
}

private fun DrawScope.drawLiveThumbstickOverlay(
    wellCenter: Offset,
    wellRadius: Float,
    capRadius: Float,
    x: Float,
    y: Float,
    pressed: Boolean,
    accent: Color
) {
    val moved = abs(x) > 0.015f || abs(y) > 0.015f
    if (!moved && !pressed) return

    val maxTravel = wellRadius * 0.44f
    val capCenter = Offset(
        wellCenter.x + x.coerceIn(-1f, 1f) * maxTravel,
        wellCenter.y + y.coerceIn(-1f, 1f) * maxTravel
    )

    // Subtle dark well mask so displaced thumbstick looks crisp & natural
    drawCircle(Color(0xD910141F), wellRadius * 0.92f, wellCenter)
    drawCircle(
        color = if (pressed) Color.White else accent.copy(alpha = 0.7f),
        radius = wellRadius * 0.92f,
        center = wellCenter,
        style = Stroke(width = if (pressed) 2.2.dp.toPx() else 1.4.dp.toPx())
    )

    // Vector guide line from center to live stick cap
    drawLine(accent.copy(alpha = 0.65f), wellCenter, capCenter, 2.dp.toPx(), StrokeCap.Round)

    // Realistic 3D-shaded moving DualSense stick cap
    drawCircle(
        brush = Brush.radialGradient(
            colors = if (pressed) listOf(accent, Color(0xFF152238))
            else listOf(Color(0xFF3E4554), Color(0xFF1D222D)),
            center = capCenter,
            radius = capRadius
        ),
        radius = capRadius,
        center = capCenter
    )
    drawCircle(
        color = if (pressed) Color.White else accent.copy(alpha = 0.85f),
        radius = capRadius,
        center = capCenter,
        style = Stroke(width = 1.6.dp.toPx())
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.22f),
        radius = capRadius * 0.66f,
        center = capCenter,
        style = Stroke(width = 1.dp.toPx())
    )
}

@Composable
private fun StickTelemetryBox(
    label: String,
    x: Float,
    y: Float,
    triggerLabel: String,
    triggerValue: Float,
    triggerMode: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Ps5GlassBorder, RoundedCornerShape(16.dp))
            .padding(8.dp)
    ) {
        Canvas(modifier = Modifier.size(34.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension / 2f - 2.dp.toPx()
            drawCircle(Color(0xB3060A14), r, c)
            drawCircle(Color.White.copy(alpha = 0.18f), r, c, style = Stroke(1.dp.toPx()))
            drawLine(Color.White.copy(alpha = 0.10f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 0.8.dp.toPx())
            drawLine(Color.White.copy(alpha = 0.10f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 0.8.dp.toPx())

            val dot = Offset(c.x + x.coerceIn(-1f, 1f) * r, c.y + y.coerceIn(-1f, 1f) * r)
            drawLine(accent.copy(alpha = 0.65f), c, dot, 1.4.dp.toPx())
            drawCircle(Color.White, 3.0.dp.toPx(), dot)
        }

        Spacer(Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(label, color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(
                    "$triggerLabel:${(triggerValue * 100).roundToInt()}%",
                    color = Ps5TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = "X:${"%+.2f".format(x)} Y:${"%+.2f".format(y)}",
                color = Ps5TextPrimary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
            Text(
                text = triggerMode,
                color = Ps5TextSecondary,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Interactive force-vs-travel curve preview for a DualSense adaptive trigger,
 * overlaid with a live vertical playhead showing real-time trigger pull.
 */
@Composable
fun TriggerForceCurveGraph(
    config: TriggerConfig,
    liveValue: Float,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp)
    ) {
        val w = size.width
        val h = size.height
        val padTop = 10.dp.toPx()
        val padBot = 10.dp.toPx()
        val usableH = h - padTop - padBot

        for (i in 0..3) {
            val y = padTop + usableH * (i / 3f)
            drawLine(
                color = Color.White.copy(alpha = 0.06f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx()
            )
        }
        for (i in 1..4) {
            val x = w * (i / 5f)
            drawLine(
                color = Color.White.copy(alpha = 0.05f),
                start = Offset(x, padTop),
                end = Offset(x, h - padBot),
                strokeWidth = 1.dp.toPx()
            )
        }

        val steps = 80
        val startNorm = (config.startPosition / 255f).coerceIn(0f, 0.95f)
        val endNorm = (config.endPosition / 255f).coerceIn((startNorm + 0.05f).coerceAtMost(0.99f), 1f)
        val forceNorm = (config.force / 255f).coerceIn(0f, 1f)

        val linePath = Path()
        val fillPath = Path()

        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val yForce = when (config.mode) {
                TriggerMode.OFF -> 0.05f
                TriggerMode.RESISTANCE, TriggerMode.SDK_FEEDBACK -> {
                    if (t >= startNorm) forceNorm else 0.05f
                }
                TriggerMode.WEAPON, TriggerMode.SDK_WEAPON -> {
                    when {
                        t < startNorm -> 0.06f
                        t <= endNorm -> forceNorm
                        else -> 0.12f
                    }
                }
                TriggerMode.VIBRATION, TriggerMode.SDK_VIBRATION -> {
                    if (t >= startNorm) {
                        val cycles = (config.frequency / 5f).coerceIn(2f, 12f)
                        val wave = (sin((t - startNorm) * cycles * 2f * PI.toFloat()) + 1f) * 0.5f
                        (forceNorm * (0.35f + 0.65f * wave)).coerceIn(0.05f, 1f)
                    } else 0.05f
                }
            }

            val x = t * w
            val y = (h - padBot) - yForce * usableH
            if (i == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h - padBot)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, h - padBot)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(accentColor.copy(alpha = 0.34f), accentColor.copy(alpha = 0.02f)),
                startY = padTop,
                endY = h - padBot
            )
        )
        drawPath(
            path = linePath,
            color = accentColor,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        val pullX = liveValue.coerceIn(0f, 1f) * w
        drawLine(
            color = Color.White.copy(alpha = 0.90f),
            start = Offset(pullX, padTop),
            end = Offset(pullX, h - padBot),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(
            color = Color.White,
            radius = 4.dp.toPx(),
            center = Offset(pullX, h - padBot)
        )
    }
}
