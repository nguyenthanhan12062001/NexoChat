package com.nexochat.an.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nexochat.an.R

/**
 * Monochrome cute Nexo Chat bubble + sparkle mark scaled to a 24dp viewport.
 */
val PromptMark: ImageVector = ImageVector.Builder(
    name = "PromptMark",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        // Upper smiling bubble arch
        moveTo(2.4f, 11.2f)
        curveTo(4.2f, 5.2f, 8.2f, 3.4f, 12f, 3.4f)
        curveTo(15.8f, 3.4f, 19.8f, 5.2f, 21.6f, 11.2f)
        lineTo(18.8f, 11.2f)
        curveTo(17.4f, 7.2f, 14.6f, 6.1f, 12f, 6.1f)
        curveTo(9.4f, 6.1f, 6.6f, 7.2f, 5.2f, 11.2f)
        close()
    }
    path(fill = SolidColor(Color.Black)) {
        // Lower bubble smile with cute chat tail
        moveTo(21.6f, 12.8f)
        curveTo(19.8f, 18.8f, 15.8f, 20.6f, 12f, 20.6f)
        curveTo(9.6f, 20.6f, 7.4f, 19.8f, 5.8f, 18.3f)
        lineTo(2.3f, 20.2f)
        lineTo(3.4f, 16.0f)
        curveTo(2.9f, 15.0f, 2.6f, 14.0f, 2.4f, 12.8f)
        lineTo(5.2f, 12.8f)
        curveTo(6.6f, 16.8f, 9.4f, 17.9f, 12f, 17.9f)
        curveTo(14.6f, 17.9f, 17.4f, 16.8f, 18.8f, 12.8f)
        close()
    }
    path(fill = SolidColor(Color.Black)) {
        // Central sparkle
        moveTo(12f, 7.7f)
        lineTo(13.0f, 11.0f)
        lineTo(16.3f, 12f)
        lineTo(13.0f, 13.0f)
        lineTo(12f, 16.3f)
        lineTo(11.0f, 13.0f)
        lineTo(7.7f, 12f)
        lineTo(11.0f, 11.0f)
        close()
    }
}.build()

/**
 * Brand tile displaying the cheerful Nexo Chat mascot logo inside a rounded squircle.
 */
@Composable
fun HarnessMark(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(R.drawable.img_nexo_logo),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f)),
    )
}
