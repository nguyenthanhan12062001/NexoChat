package com.nexochat.an.ui.chat.components

import android.graphics.Matrix
import android.graphics.SweepGradient
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nexochat.an.data.SparkleLevel
import com.nexochat.an.ui.theme.LocalSparkleLevel
import com.nexochat.an.ui.theme.LocalThemePack
import kotlin.math.floor

private const val SEGMENTS = 40
private const val TAIL = 0.38f
private const val LEAD = 0.04f

/**
 * A solid outline with an optional bright arc travelling around it, like the
 * text shimmer but along the border.
 *
 * [intensity] fades the arc in and out (0 draws the plain [base] outline) and
 * [phase] moves its head around the shape once per 0..1 cycle. Both are read in
 * the draw phase, so animating them never recomposes the caller. [arcs] spreads
 * evenly spaced copies of the arc around larger shapes.
 */
internal fun Modifier.shimmerOutline(
    shape: Shape,
    base: Color,
    glow: Color,
    width: Dp = 1.5.dp,
    arcs: Int = 1,
    intensity: () -> Float,
    phase: () -> Float,
): Modifier = drawWithContent {
    drawContent()
    val stroke = width.toPx()
    val strength = intensity().coerceIn(0f, 1f)
    inset(stroke / 2f) {
        val brush = if (strength < 0.01f) SolidColor(base) else {
            val head = phase()
            val colors = IntArray(SEGMENTS + 1) { step ->
                lerp(base, glow, arcIntensity(step / SEGMENTS.toFloat(), 0f, arcs) * strength).toArgb()
            }
            val positions = FloatArray(SEGMENTS + 1) { step -> step / SEGMENTS.toFloat() }
            val shader = SweepGradient(center.x, center.y, colors, positions)
            val matrix = Matrix().apply { postRotate(head * 360f, center.x, center.y) }
            shader.setLocalMatrix(matrix)
            ShaderBrush(shader)
        }
        drawOutline(shape.createOutline(size, layoutDirection, this), brush, style = Stroke(stroke))
    }
}

/**
 * Draws a soft theme-driven gradient border with an optional travelling sparkle arc
 * when [active] is true and [LocalSparkleLevel] is enabled.
 */
@Composable
internal fun Modifier.themedSparkleBorder(
    shape: Shape,
    active: Boolean,
    width: Dp = 1.5.dp,
    baseColor: Color? = null,
    alwaysShowGradient: Boolean = false,
): Modifier {
    val pack = LocalThemePack.current
    val sparkleLevel = LocalSparkleLevel.current
    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    val fallbackBase = baseColor ?: scheme.outlineVariant.copy(alpha = 0.35f)
    val sparkle = pack.sparkle

    if (sparkleLevel == SparkleLevel.OFF && !alwaysShowGradient) {
        return if (active && baseColor != null) {
            this.drawWithContent {
                drawContent()
                val stroke = width.toPx()
                inset(stroke / 2f) {
                    drawOutline(shape.createOutline(size, layoutDirection, this), SolidColor(baseColor), style = Stroke(stroke))
                }
            }
        } else this
    }

    val animateGlow = active && sparkleLevel != SparkleLevel.OFF && sparkle?.glowColor != null
    val borderColors = sparkle?.borderGradient?.colors?.takeIf { it.size >= 2 }
        ?: pack.gradient?.colors?.takeIf { it.size >= 2 }
        ?: listOf(scheme.primary.copy(alpha = 0.65f), scheme.tertiary.copy(alpha = 0.55f))

    return composed {
        val phase = if (animateGlow) {
            val transition = rememberInfiniteTransition(label = "themedSparkleBorder")
            val value by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(if (sparkleLevel == SparkleLevel.FULL) 2000 else 2800, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "sparklePhase",
            )
            value
        } else 0f

        val arcs = if (sparkleLevel == SparkleLevel.FULL) (sparkle?.glowArcs ?: 1).coerceAtLeast(2) else (sparkle?.glowArcs ?: 1)
        val glow = sparkle?.glowColor ?: scheme.primary
        val glowStrength = when {
            !animateGlow -> 0f
            sparkleLevel == SparkleLevel.FULL -> 0.95f
            else -> 0.65f
        }
        val gradientBrush = remember(borderColors, active, alwaysShowGradient, fallbackBase) {
            if (active || alwaysShowGradient) Brush.linearGradient(borderColors) else SolidColor(fallbackBase)
        }
        val glowColors = remember(glow, arcs, glowStrength) {
            if (glowStrength <= 0.01f) null
            else IntArray(SEGMENTS + 1) { step ->
                lerp(Color.Transparent, glow, arcIntensity(step / SEGMENTS.toFloat(), 0f, arcs) * glowStrength).toArgb()
            }
        }
        val glowPositions = remember(glowStrength) {
            if (glowStrength <= 0.01f) null
            else FloatArray(SEGMENTS + 1) { step -> step / SEGMENTS.toFloat() }
        }
        val matrix = remember { Matrix() }

        drawWithContent {
            drawContent()
            val stroke = width.toPx()
            inset(stroke / 2f) {
                val outline = shape.createOutline(size, layoutDirection, this)
                if (active || alwaysShowGradient || baseColor != null) {
                    drawOutline(outline, gradientBrush, style = Stroke(stroke))
                }
                if (glowColors != null && glowPositions != null) {
                    val shader = SweepGradient(center.x, center.y, glowColors, glowPositions)
                    matrix.reset()
                    matrix.postRotate(phase * 360f, center.x, center.y)
                    shader.setLocalMatrix(matrix)
                    drawOutline(outline, ShaderBrush(shader), style = Stroke(stroke * 1.15f))
                }
            }
        }
    }
}

/** Sharp head, fading tail: 1 at an arc head, 0 outside its tail. */
private fun arcIntensity(position: Float, head: Float, arcs: Int): Float {
    var best = 0f
    for (arc in 0 until arcs.coerceAtLeast(1)) {
        var delta = position - (head + arc.toFloat() / arcs.coerceAtLeast(1))
        delta -= floor(delta + 0.5f)
        val value = if (delta <= 0f) {
            val t = (1f + delta / TAIL).coerceAtLeast(0f)
            t * t
        } else (1f - delta / LEAD).coerceAtLeast(0f)
        if (value > best) best = value
    }
    return best
}

