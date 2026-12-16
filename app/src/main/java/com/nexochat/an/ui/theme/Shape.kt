package com.nexochat.an.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Corner radii for a fresh, soft, expressive feel.
 *
 * Generous rounded corners keep cards, bubbles, chips, and sheets playful
 * and cohesive while reserving true pills (CircleShape) for chips and actions.
 */
val HarnessShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

internal fun scaledShapes(scale: Float): Shapes {
    val s = scale.coerceIn(0.6f, 1.25f)
    if (s == 1f) return HarnessShapes
    return Shapes(
        extraSmall = RoundedCornerShape((10f * s).dp),
        small = RoundedCornerShape((14f * s).dp),
        medium = RoundedCornerShape((20f * s).dp),
        large = RoundedCornerShape((28f * s).dp),
        extraLarge = RoundedCornerShape((36f * s).dp),
    )
}

