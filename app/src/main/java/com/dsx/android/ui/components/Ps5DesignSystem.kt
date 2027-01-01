package com.dsx.android.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dsx.android.ui.theme.Ps5Blue
import com.dsx.android.ui.theme.Ps5BlueBright
import com.dsx.android.ui.theme.Ps5DeepNavyBottom
import com.dsx.android.ui.theme.Ps5FocusWhite
import com.dsx.android.ui.theme.Ps5GlassBorder
import com.dsx.android.ui.theme.Ps5GlassFillBottom
import com.dsx.android.ui.theme.Ps5GlassFillTop
import com.dsx.android.ui.theme.Ps5GlowCyan
import com.dsx.android.ui.theme.Ps5GoldParticle
import com.dsx.android.ui.theme.Ps5MidnightMid
import com.dsx.android.ui.theme.Ps5ObsidianTop
import com.dsx.android.ui.theme.Ps5TextOnWhite
import com.dsx.android.ui.theme.Ps5TextSecondary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Iconic PlayStation 5 Home Screen animated dark sapphire & warm golden bokeh particle backdrop.
 */
@Composable
fun Ps5AnimatedBackdrop(
    accentColor: Color = Ps5BlueBright,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "ps5_bg")
    val drift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "drift"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val angle = drift * 2f * PI.toFloat()

        // Base PS5 vertical obsidian-to-midnight gradient
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Ps5ObsidianTop, Ps5MidnightMid, Ps5DeepNavyBottom)
            )
        )

        // Flowing PlayStation Sapphire light wave (top-left sweeping)
        val c1 = Offset(
            x = w * (0.25f + 0.16f * sin(angle)),
            y = h * (0.14f + 0.05f * cos(angle))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Ps5Blue.copy(alpha = 0.34f), Color.Transparent),
                center = c1,
                radius = w * 0.85f
            ),
            radius = w * 0.85f,
            center = c1
        )

        // Dynamic Lightbar tint aura (center-right)
        val c2 = Offset(
            x = w * (0.78f + 0.12f * cos(angle * 0.8f)),
            y = h * (0.38f + 0.08f * sin(angle * 0.8f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accentColor.copy(alpha = 0.20f), Color.Transparent),
                center = c2,
                radius = w * 0.72f
            ),
            radius = w * 0.72f,
            center = c2
        )

        // Signature PS5 subtle golden shimmer band (bottom)
        val c3 = Offset(
            x = w * (0.45f - 0.18f * sin(angle)),
            y = h * 0.88f
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Ps5GoldParticle.copy(alpha = 0.12f), Color.Transparent),
                center = c3,
                radius = w * 0.65f
            ),
            radius = w * 0.65f,
            center = c3
        )

        // Signature PS5 floating golden & blue bokeh dust particles
        for (i in 0 until 18) {
            val seed = i * 1.6180339f
            val px = ((seed * 0.37f + drift * (0.04f + (i % 3) * 0.02f)) % 1.0f) * w
            val py = (((i * 0.19f) - drift * (0.08f + (i % 4) * 0.025f) + 2f) % 1.0f) * h
            val r = (1.2f + (i % 4) * 0.9f).dp.toPx()
            val alpha = 0.14f + 0.22f * ((sin(angle + seed * 4f) + 1f) * 0.5f)
            val color = if (i % 3 == 0) Ps5GoldParticle else Ps5GlowCyan
            drawCircle(
                color = color.copy(alpha = alpha),
                radius = r,
                center = Offset(px, py)
            )
        }
    }
}

/**
 * Iconic PlayStation △ ○ × □ vector emblem for the PS5 top status bar.
 */
@Composable
fun PlayStationSymbolsLogo(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(width = 62.dp, height = 14.dp)) {
        val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val s = 4.6.dp.toPx()
        val cy = size.height * 0.5f

        // Triangle
        val x1 = 7.dp.toPx()
        val tri = Path().apply {
            moveTo(x1, cy - s)
            lineTo(x1 + s, cy + s * 0.85f)
            lineTo(x1 - s, cy + s * 0.85f)
            close()
        }
        drawPath(tri, Color.White.copy(alpha = 0.9f), style = stroke)

        // Circle
        val x2 = 23.dp.toPx()
        drawCircle(Color.White.copy(alpha = 0.9f), s * 0.92f, Offset(x2, cy), style = stroke)

        // Cross
        val x3 = 39.dp.toPx()
        val k = s * 0.82f
        drawLine(Ps5GlowCyan, Offset(x3 - k, cy - k), Offset(x3 + k, cy + k), stroke.width, StrokeCap.Round)
        drawLine(Ps5GlowCyan, Offset(x3 + k, cy - k), Offset(x3 - k, cy + k), stroke.width, StrokeCap.Round)

        // Square
        val x4 = 55.dp.toPx()
        drawRect(
            Color.White.copy(alpha = 0.9f),
            topLeft = Offset(x4 - k, cy - k),
            size = Size(k * 2f, k * 2f),
            style = stroke
        )
    }
}

/**
 * Authentic PlayStation 5 3-bar controller battery indicator.
 */
@Composable
fun Ps5BatteryPill(percent: Int?, modifier: Modifier = Modifier) {
    val pct = percent ?: return
    val bars = when {
        pct >= 70 -> 3
        pct >= 35 -> 2
        pct >= 12 -> 1
        else -> 0
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Ps5GlassBorder, RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 5.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 1..3) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(
                            if (i <= bars) {
                                if (pct <= 20) Color(0xFFFF5A6E) else Color.White
                            } else {
                                Color.White.copy(alpha = 0.20f)
                            }
                        )
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = "$pct%",
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/**
 * PS5 Control Center Floating Frosted Capsule Navigation Dock.
 */
data class Ps5NavItem(val label: String, val icon: ImageVector)

@Composable
fun Ps5FloatingControlDock(
    items: List<Ps5NavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xEB151D30), Color(0xF50B101D))
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.06f))
                    ),
                    shape = RoundedCornerShape(30.dp)
                )
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            items.forEachIndexed { idx, item ->
                val selected = idx == selectedIndex
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            if (selected) Color.White else Color.Transparent
                        )
                        .clickable { onSelect(idx) }
                        .padding(vertical = 7.dp, horizontal = 2.dp)
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = if (selected) Ps5TextOnWhite else Ps5TextSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.label,
                        color = if (selected) Ps5TextOnWhite else Ps5TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * PlayStation 5 Frosted Glass Card with crisp subtle top specular highlight and optional white focus halo.
 */
@Composable
fun Ps5GlassCard(
    focused: Boolean = false,
    paddingDp: Int = 14,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val borderBrush = if (focused) {
        Brush.verticalGradient(listOf(Ps5FocusWhite, Ps5GlowCyan.copy(alpha = 0.7f)))
    } else {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.05f)))
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(Ps5GlassFillTop, Ps5GlassFillBottom)
                )
            )
            .border(width = if (focused) 1.6.dp else 1.dp, brush = borderBrush, shape = shape)
            .padding(paddingDp.dp)
    ) {
        content()
    }
}

/**
 * Iconic PS5 Pure-White Pill Primary Action Button (dark navy text, crisp PlayStation tactile feel).
 */
@Composable
fun Ps5PrimaryPillButton(
    text: String,
    icon: ImageVector? = null,
    isDanger: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor = if (isDanger) Color(0xFFFF4B63) else Color.White
    val fgColor = if (isDanger) Color.White else Ps5TextOnWhite
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = fgColor,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 0.3.sp,
            maxLines = 1
        )
    }
}

/**
 * Iconic PS5 Frosted Secondary Pill Button.
 */
@Composable
fun Ps5SecondaryPillButton(
    text: String,
    icon: ImageVector? = null,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.08f))
            .border(
                width = 1.dp,
                color = if (selected) Color.White else Color.White.copy(alpha = 0.22f),
                shape = RoundedCornerShape(50)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp)
    ) {
        val fg = if (selected) Ps5TextOnWhite else Color.White
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = text,
            color = fg,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 12.sp,
            maxLines = 1
        )
    }
}
