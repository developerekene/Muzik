package com.devekene.muzik.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.devekene.muzik.data.model.VisualizerFrame
import com.devekene.muzik.data.model.VisualizerMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun AudioVisualizerCanvas(
    frame: VisualizerFrame,
    mode: VisualizerMode,
    isPlaying: Boolean,
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "visualizer_spin")
    val spinAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vinyl_rotation"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val bands = frame.bands
        if (bands.isEmpty()) return@Canvas

        when (mode) {
            VisualizerMode.STUDIO_BARS -> {
                val count = bands.size
                val gap = size.width * 0.012f
                val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(3f)
                val maxH = size.height * 0.88f

                for (i in 0 until count) {
                    val level = if (isPlaying) bands[i].coerceIn(0.06f, 1f) else 0.06f
                    val h = (maxH * level).coerceAtLeast(6f)
                    val x = i * (barWidth + gap)
                    val y = size.height - h
                    val frac = i / (count - 1).coerceAtLeast(1).toFloat()
                    val color = lerpColor(primaryColor, secondaryColor, frac)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(color, color.copy(alpha = 0.35f)),
                            startY = y,
                            endY = size.height
                        ),
                        topLeft = Offset(x, y),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }
            }

            VisualizerMode.RADIAL_PULSE -> {
                val center = Offset(size.width / 2f, size.height / 2f)
                val baseRadius = min(size.width, size.height) * 0.25f
                val maxExtend = min(size.width, size.height) * 0.21f
                val pulse = if (isPlaying) frame.beatEnergy * 18f else 0f

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.24f + frame.beatEnergy * 0.2f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = baseRadius + maxExtend + pulse
                    ),
                    radius = baseRadius + maxExtend + pulse,
                    center = center
                )

                val totalSpokes = bands.size * 2
                for (i in 0 until totalSpokes) {
                    val level = if (isPlaying) bands[i % bands.size].coerceIn(0.08f, 1f) else 0.08f
                    val angleRad = (i.toDouble() / totalSpokes) * 2.0 * PI
                    val startR = baseRadius + pulse * 0.35f
                    val endR = startR + maxExtend * level
                    val start = Offset(
                        center.x + (cos(angleRad) * startR).toFloat(),
                        center.y + (sin(angleRad) * startR).toFloat()
                    )
                    val end = Offset(
                        center.x + (cos(angleRad) * endR).toFloat(),
                        center.y + (sin(angleRad) * endR).toFloat()
                    )
                    val frac = (i % bands.size) / bands.size.toFloat()
                    drawLine(
                        color = lerpColor(primaryColor, secondaryColor, frac),
                        start = start,
                        end = end,
                        strokeWidth = 4.5f,
                        cap = StrokeCap.Round
                    )
                }
            }

            VisualizerMode.VINYL_GROOVE -> {
                val center = Offset(size.width / 2f, size.height / 2f)
                val outerR = min(size.width, size.height) * 0.45f
                val rotation = if (isPlaying) spinAngle else 0f

                rotate(degrees = rotation, pivot = center) {
                    // Subtle concentric vinyl grooves
                    for (ring in 1..6) {
                        val r = outerR * (0.38f + ring * 0.1f)
                        val energy = if (isPlaying) bands[(ring * 3) % bands.size] else 0.05f
                        drawCircle(
                            color = primaryColor.copy(alpha = (0.12f + energy * 0.22f).coerceIn(0.08f, 0.45f)),
                            radius = r,
                            center = center,
                            style = Stroke(width = 2f + energy * 2.5f)
                        )
                    }
                    // Center spindle marker
                    drawCircle(
                        color = secondaryColor.copy(alpha = 0.7f),
                        radius = outerR * 0.14f,
                        center = center,
                        style = Stroke(width = 4f)
                    )
                }

                // Live waveform ribbon across the lower third
                val wave = frame.waveform
                if (wave.size >= 4) {
                    val path = Path()
                    val midY = size.height * 0.78f
                    val amp = size.height * 0.15f
                    wave.forEachIndexed { idx, sample ->
                        val x = (idx.toFloat() / (wave.size - 1)) * size.width
                        val y = midY + (if (isPlaying) sample else 0f) * amp
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = secondaryColor,
                        style = Stroke(width = 4f, cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}

private fun lerpColor(start: Color, end: Color, fraction: Float): Color {
    val t = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + (end.red - start.red) * t,
        green = start.green + (end.green - start.green) * t,
        blue = start.blue + (end.blue - start.blue) * t,
        alpha = start.alpha + (end.alpha - start.alpha) * t
    )
}
