package com.letscode.buddy.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letscode.buddy.ui.theme.JetBrainsMono
import kotlin.math.PI
import kotlin.math.sin

enum class OrbMode { IDLE, LISTENING, THINKING, SPEAKING, RINGING }

/** The brand mark and emotional centre of the app: a living `</>` orb. */
@Composable
fun BuddyOrb(size: Dp = 96.dp, mode: OrbMode = OrbMode.IDLE, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val surface = MaterialTheme.colorScheme.surface
    val surfaceHigh = MaterialTheme.colorScheme.surfaceVariant
    val infinite = rememberInfiniteTransition(label = "orb")
    val active = mode != OrbMode.IDLE
    val rotMs = when (mode) {
        OrbMode.THINKING -> 1300
        OrbMode.RINGING -> 2000
        OrbMode.SPEAKING -> 3200
        OrbMode.LISTENING -> 5000
        OrbMode.IDLE -> 14000
    }
    val rot by infinite.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(rotMs, easing = LinearEasing), RepeatMode.Restart),
        label = "rot",
    )
    val pulse by infinite.animateFloat(
        0.95f, if (active) 1.06f else 1.015f,
        infiniteRepeatable(tween(if (mode == OrbMode.SPEAKING) 520 else 1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    val ring by infinite.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(if (mode == OrbMode.RINGING) 1100 else 1900, easing = LinearEasing), RepeatMode.Restart),
        label = "ring",
    )
    val measurer = rememberTextMeasurer()

    Canvas(modifier.size(size)) {
        val w = this.size.width
        val c = Offset(w / 2f, w / 2f)
        val r = w * 0.34f

        // Soft glow halo
        drawCircle(
            brush = Brush.radialGradient(
                listOf(primary.copy(alpha = if (active) 0.34f else 0.18f), Color.Transparent),
                center = c,
                radius = w * 0.62f * pulse,
            ),
            radius = w * 0.62f * pulse,
            center = c,
        )

        // Expanding "sonar" rings while ringing / listening
        if (mode == OrbMode.RINGING || mode == OrbMode.LISTENING) {
            val rr = r * (1.08f + ring * 0.8f)
            val alpha = (1f - ring) * (if (mode == OrbMode.RINGING) 0.6f else 0.34f)
            drawCircle(
                color = primary.copy(alpha = alpha.coerceIn(0f, 1f)),
                radius = rr,
                center = c,
                style = Stroke(width = 2.dp.toPx()),
            )
        }
        if (mode == OrbMode.RINGING) {
            val rr2 = r * (1.08f + ((ring + 0.5f) % 1f) * 0.8f)
            val alpha2 = (1f - ((ring + 0.5f) % 1f)) * 0.4f
            drawCircle(
                color = secondary.copy(alpha = alpha2.coerceIn(0f, 1f)),
                radius = rr2,
                center = c,
                style = Stroke(width = 2.dp.toPx()),
            )
        }

        // Rotating comet ring
        val ringRadius = r * 1.27f
        val ringTopLeft = Offset(c.x - ringRadius, c.y - ringRadius)
        val ringSize = Size(ringRadius * 2f, ringRadius * 2f)
        rotate(rot, pivot = c) {
            drawArc(
                brush = Brush.sweepGradient(listOf(primary, secondary, tertiary, primary), center = c),
                startAngle = 0f,
                sweepAngle = 250f,
                useCenter = false,
                topLeft = ringTopLeft,
                size = ringSize,
                style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
                color = secondary.copy(alpha = 0.5f),
                startAngle = 185f,
                sweepAngle = 55f,
                useCenter = false,
                topLeft = ringTopLeft,
                size = ringSize,
                style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round),
            )
        }

        // Core
        val coreR = r * pulse
        drawCircle(
            brush = Brush.radialGradient(
                listOf(surfaceHigh, surface),
                center = Offset(c.x - coreR * 0.35f, c.y - coreR * 0.4f),
                radius = coreR * 1.9f,
            ),
            radius = coreR,
            center = c,
        )
        drawCircle(color = primary.copy(alpha = 0.55f), radius = coreR, center = c, style = Stroke(width = 1.5.dp.toPx()))

        // `</>` glyph
        val fontPx = w * 0.185f
        val layout = measurer.measure(
            AnnotatedString("</>"),
            style = TextStyle(
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.Bold,
                fontSize = fontPx.toSp(),
                color = primary,
            ),
        )
        drawText(
            layout,
            topLeft = Offset(c.x - layout.size.width / 2f, c.y - layout.size.height / 2f),
        )
    }
}

/** Ambient app background: ink canvas, soft brand glows and a whisper-quiet dot grid. */
@Composable
fun BuddyBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val bg = MaterialTheme.colorScheme.background
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val fg = MaterialTheme.colorScheme.onBackground
    Box(modifier.fillMaxSize().background(bg)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Whisper-quiet ambience: much softer glows and a sparse, faint dot grid so the
            // content cards stay the focus instead of competing with a busy "cockpit" backdrop.
            drawRect(
                brush = Brush.radialGradient(
                    listOf(secondary.copy(alpha = 0.075f), Color.Transparent),
                    center = Offset(w * 0.05f, h * 0.02f),
                    radius = w * 0.95f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    listOf(primary.copy(alpha = 0.045f), Color.Transparent),
                    center = Offset(w * 1.02f, h * 0.4f),
                    radius = w * 0.9f,
                ),
            )
            val step = 36.dp.toPx()
            val points = ArrayList<Offset>()
            var y = step / 2f
            while (y < h) {
                var x = step / 2f
                while (x < w) {
                    points += Offset(x, y)
                    x += step
                }
                y += step
            }
            if (points.isNotEmpty()) {
                drawPoints(
                    points = points,
                    pointMode = PointMode.Points,
                    color = fg.copy(alpha = 0.035f),
                    strokeWidth = 1.8.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        content()
    }
}

/** Animated equaliser bars used whenever Buddy is listening or speaking. */
@Composable
fun WaveformBars(
    active: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    bars: Int = 5,
) {
    val t by rememberInfiniteTransition(label = "wave").animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(950, easing = LinearEasing)),
        label = "t",
    )
    Canvas(modifier.size(width = (bars * 8).dp, height = 28.dp)) {
        val bw = 3.5.dp.toPx()
        val gap = (size.width - bars * bw) / (bars - 1).coerceAtLeast(1)
        val maxH = size.height
        for (i in 0 until bars) {
            val phase = (t * 2f * PI + i * 0.85).toFloat()
            val level = if (active) 0.28f + 0.72f * ((sin(phase) + 1f) / 2f) else 0.24f
            val h = maxH * level.coerceIn(0.18f, 1f)
            drawRoundRect(
                color = color.copy(alpha = if (active) 1f else 0.5f),
                topLeft = Offset(i * (bw + gap), (maxH - h) / 2f),
                size = Size(bw, h),
                cornerRadius = CornerRadius(bw / 2f, bw / 2f),
            )
        }
    }
}

/** Three breathing dots for "thinking" states. */
@Composable
fun TypingDots(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val t by rememberInfiniteTransition(label = "dots").animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(1000, easing = LinearEasing)),
        label = "t",
    )
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            val phase = (t * 2f * PI + i * 0.85).toFloat()
            val a = 0.25f + 0.75f * ((sin(phase) + 1f) / 2f)
            Box(Modifier.size(6.dp).background(color.copy(alpha = a.coerceIn(0.2f, 1f)), CircleShape))
        }
    }
}
