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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vision.ai.core.AgentState
import com.vision.ai.core.HudThemePalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Futuristic 3D-style holographic glowing orb / wireframe avatar
 * merging Duix-Avatar voice-reactive waveforms, OpenJarvis Arc Reactor rings,
 * and OpenUltron 7-color dynamic state hues.
 */
@Composable
fun HologramOrbCanvas(
    state: AgentState,
    amplitude: Float,
    palette: HudThemePalette,
    modifier: Modifier = Modifier,
    height: Dp = 250.dp
) {
    val infinite = rememberInfiniteTransition(label = "holo")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (state == AgentState.THINKING) 4200 else 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse"
    )

    val coreColor = when (state) {
        AgentState.IDLE -> palette.primary
        AgentState.LISTENING -> Color(0xFF00E676)
        AgentState.THINKING -> Color(0xFFBB86FC)
        AgentState.ACTING -> Color(0xFFFFC107)
        AgentState.SPEAKING -> palette.accent
        AgentState.ERROR -> Color(0xFFFF1744)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val baseR = minOf(size.width, size.height) * 0.30f
        val ampBoost = amplitude.coerceIn(0f, 1f) * (baseR * 0.24f)
        val breath = sin(pulse) * (baseR * 0.045f)
        val orbR = baseR + breath + ampBoost

        // Subtle HUD background grid rings
        drawCircle(
            color = coreColor.copy(alpha = 0.08f),
            radius = baseR * 1.65f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.5f)
        )
        drawCircle(
            color = coreColor.copy(alpha = 0.14f),
            radius = baseR * 1.42f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.2f)
        )

        // Radial holographic glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    coreColor.copy(alpha = 0.42f + amplitude * 0.25f),
                    coreColor.copy(alpha = 0.12f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = orbR * 1.85f
            ),
            radius = orbR * 1.85f,
            center = Offset(cx, cy)
        )

        // Arc Reactor outer tick ring (OpenJarvis signature)
        val tickCount = 36
        val tickInner = baseR * 1.24f
        val tickOuter = baseR * 1.33f
        for (i in 0 until tickCount) {
            val angleDeg = i * (360f / tickCount) + spin * 0.35f
            val rad = Math.toRadians(angleDeg.toDouble())
            val active = (i % 3 == 0)
            drawLine(
                color = coreColor.copy(alpha = if (active) 0.85f else 0.26f),
                start = Offset(cx + (cos(rad) * tickInner).toFloat(), cy + (sin(rad) * tickInner).toFloat()),
                end = Offset(cx + (cos(rad) * (if (active) tickOuter + 5f else tickOuter)).toFloat(), cy + (sin(rad) * (if (active) tickOuter + 5f else tickOuter)).toFloat()),
                strokeWidth = if (active) 3f else 1.5f,
                cap = StrokeCap.Round
            )
        }

        // Counter-rotating orbital arcs
        val arcR1 = baseR * 1.15f
        val arcSize1 = Size(arcR1 * 2f, arcR1 * 2f)
        val arcTL1 = Offset(cx - arcR1, cy - arcR1)
        drawArc(
            color = coreColor.copy(alpha = 0.9f),
            startAngle = spin,
            sweepAngle = 78f,
            useCenter = false,
            topLeft = arcTL1,
            size = arcSize1,
            style = Stroke(width = 4.5f, cap = StrokeCap.Round)
        )
        drawArc(
            color = palette.secondary.copy(alpha = 0.7f),
            startAngle = spin + 180f,
            sweepAngle = 78f,
            useCenter = false,
            topLeft = arcTL1,
            size = arcSize1,
            style = Stroke(width = 4.5f, cap = StrokeCap.Round)
        )

        val arcR2 = baseR * 1.48f
        val arcSize2 = Size(arcR2 * 2f, arcR2 * 2f)
        val arcTL2 = Offset(cx - arcR2, cy - arcR2)
        drawArc(
            color = coreColor.copy(alpha = 0.45f),
            startAngle = -spin * 1.4f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = arcTL2,
            size = arcSize2,
            style = Stroke(width = 2.5f, cap = StrokeCap.Round)
        )

        // 3D Wireframe Sphere (meridians + latitude rings)
        drawCircle(
            color = coreColor.copy(alpha = 0.85f),
            radius = orbR,
            center = Offset(cx, cy),
            style = Stroke(width = 2.6f)
        )
        for (i in 0 until 4) {
            val a = Math.toRadians((spin + i * 45f).toDouble())
            val rx = abs(orbR * sin(a)).toFloat().coerceAtLeast(2f)
            drawOval(
                color = coreColor.copy(alpha = 0.34f),
                topLeft = Offset(cx - rx, cy - orbR),
                size = Size(rx * 2f, orbR * 2f),
                style = Stroke(width = 1.6f)
            )
        }
        val latLevels = listOf(-0.62f, -0.32f, 0f, 0.32f, 0.62f)
        for (f in latLevels) {
            val dy = orbR * f
            val lr = orbR * sqrt((1f - f * f).coerceAtLeast(0f))
            val lh = lr * 0.16f
            drawOval(
                color = coreColor.copy(alpha = 0.25f),
                topLeft = Offset(cx - lr, cy + dy - lh),
                size = Size(lr * 2f, lh * 2f),
                style = Stroke(width = 1.2f)
            )
        }

        // Dynamic voice-reactive equalizer waveform inside the holographic core
        val bars = 11
        val spacing = (orbR * 1.1f) / bars
        val startX = cx - ((bars - 1) * spacing) / 2f
        for (i in 0 until bars) {
            val centerFactor = 1f - abs(i - (bars - 1) / 2f) / ((bars + 1) / 2f)
            val dynamicWave = when (state) {
                AgentState.SPEAKING, AgentState.LISTENING -> {
                    val live = if (amplitude > 0.02f) amplitude else 0.35f
                    (0.18f + live * 0.85f * abs(sin(pulse * 2.8f + i * 0.7f))) * orbR * 0.85f * centerFactor
                }
                AgentState.THINKING, AgentState.ACTING ->
                    (0.22f + 0.35f * abs(sin(pulse * 3.5f + i * 0.9f))) * orbR * 0.5f * centerFactor
                AgentState.ERROR ->
                    (0.25f + 0.25f * abs(sin(pulse * 4f))) * orbR * 0.5f * centerFactor
                AgentState.IDLE ->
                    (0.08f + 0.08f * abs(sin(pulse + i * 0.6f))) * orbR * 0.5f * centerFactor
            }
            val x = startX + i * spacing
            drawLine(
                color = if (i % 2 == 0) coreColor else Color.White.copy(alpha = 0.9f),
                start = Offset(x, cy - dynamicWave),
                end = Offset(x, cy + dynamicWave),
                strokeWidth = 4.5f,
                cap = StrokeCap.Round
            )
        }

        // Orbiting neural telemetry nodes
        for (n in 0 until 6) {
            val angle = Math.toRadians((spin * 1.6f + n * 60f).toDouble())
            val nr = baseR * if (n % 2 == 0) 1.33f else 1.48f
            val nx = cx + (cos(angle) * nr).toFloat()
            val ny = cy + (sin(angle) * nr).toFloat()
            drawCircle(
                color = coreColor.copy(alpha = 0.95f),
                radius = if (n % 2 == 0) 5f else 3.5f,
                center = Offset(nx, ny)
            )
        }

        // Sweeping scanner line when THINKING or ACTING
        if (state == AgentState.ACTING || state == AgentState.THINKING) {
            val sy = cy + sin(pulse * 1.8f) * orbR
            drawLine(
                color = coreColor.copy(alpha = 0.85f),
                start = Offset(cx - orbR * 1.2f, sy),
                end = Offset(cx + orbR * 1.2f, sy),
                strokeWidth = 3f,
                cap = StrokeCap.Round
            )
        }
    }
}
