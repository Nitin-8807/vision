package com.vision.ai.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vision.ai.core.AgentState
import com.vision.ai.core.HudThemePalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import androidx.compose.ui.graphics.Path
import androidx.compose.animation.core.*

/** Cockpit core: tick ring, rotating arcs and ITACHI's original twelve-line "deep focus" style star (MIT). */
@Composable
fun HologramOrbCanvas(
    state: AgentState,
    amplitude: Float,
    palette: HudThemePalette,
    modifier: Modifier = Modifier,
    height: Dp = 250.dp
) {
    val spin by rememberInfiniteTransition(label = "core").animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(if (state == AgentState.IDLE) 24000 else 6000, easing = LinearEasing)),
        label = "spin"
    )
    Canvas(modifier.fillMaxWidth().height(height)) {
        val c = center
        val r = size.minDimension * 0.47f
        val gold = palette.primary
        drawCircle(Brush.radialGradient(listOf(gold.copy(0.35f), Color.Transparent), c, r), r, c)
        for (k in listOf(1f, 0.86f, 0.62f, 0.45f)) drawCircle(gold.copy(0.35f), r * k, c, style = Stroke(1.5f))
        for (i in 0 until 72) rotate(i * 5f, c) {
            drawLine(gold.copy(if (i % 6 == 0) 0.9f else 0.35f), Offset(c.x, c.y - r), Offset(c.x, c.y - r * 0.94f), 2f)
        }
        listOf(0.78f to 1f, 0.70f to -1.6f, 0.53f to 2.2f).forEach { (k, speed) ->
            val box = Size(r * k * 2, r * k * 2)
            val at = Offset(c.x - r * k, c.y - r * k)
            for (start in listOf(0f, 180f)) drawArc(palette.secondary, start + spin * speed, 70f, false, at, box, style = Stroke(r * 0.035f))
        }
        val star = r * 0.34f * (1f + amplitude.coerceIn(0f, 1f) * 0.25f)
        rotate(-spin, c) {
            for (i in 0 until 12) {
                val a = Math.toRadians(i * 30.0)
                val b = Math.toRadians((i + 5) * 30.0)
                drawLine(
                    palette.accent,
                    Offset(c.x + star * kotlin.math.cos(a).toFloat(), c.y + star * kotlin.math.sin(a).toFloat()),
                    Offset(c.x + star * kotlin.math.cos(b).toFloat(), c.y + star * kotlin.math.sin(b).toFloat()),
                    3f
                )
            }
            drawCircle(gold, star, c, style = Stroke(3f))
        }
        drawCircle(palette.accent, r * 0.06f, c)
        // Corner brackets
        val arm = r * 0.18f
        for (dx in listOf(-1f, 1f)) for (dy in listOf(-1f, 1f)) {
            val p = Offset(c.x + dx * r * 1.08f, c.y + dy * r * 0.9f)
            drawLine(gold, p, Offset(p.x - dx * arm, p.y), 3f)
            drawLine(gold, p, Offset(p.x, p.y - dy * arm), 3f)
        }
    }
}
