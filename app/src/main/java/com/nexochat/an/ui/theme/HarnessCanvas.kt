package com.nexochat.an.ui.theme

import android.graphics.BitmapFactory
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexochat.an.data.HarnessCanvasSettings
import com.nexochat.an.data.HarnessCanvasStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop

internal val LocalHarnessCanvasVisible = staticCompositionLocalOf { false }

@Composable
internal fun HarnessCanvasBackdrop(
    settings: HarnessCanvasSettings,
    isChat: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val file = remember(context, settings.imageId) { HarnessCanvasStore.image(context, settings.imageId) }
    val visible = file != null && settings.enabled && (if (isChat) settings.chat else settings.code)
    SideEffect { HarnessCanvasMemory.settings = settings }
    // A screen opened by navigation finds the decoded image already in memory, so its first
    // frame has the canvas instead of a bare surface that the image then fades over.
    val cacheKey = file?.let { "${it.path}:${it.lastModified()}" }
    val cached = if (visible) HarnessCanvasMemory.bitmapFor(cacheKey) else null
    val bitmap by produceState(cached, cacheKey, visible) {
        value = if (!visible) null else HarnessCanvasMemory.bitmapFor(cacheKey) ?: withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(file!!.path)?.asImageBitmap() }.getOrNull()
        }?.also { HarnessCanvasMemory.remember(cacheKey, it) }
    }
    val parentBackdrop = LocalHarnessGlassBackdrop.current
    val wallpaperBackdrop = rememberHarnessGlassScene(backgroundOnly = true)
    val combinedBackdrop = if (parentBackdrop != null && wallpaperBackdrop != null) rememberCombinedBackdrop(parentBackdrop, wallpaperBackdrop) else null
    val screen = LocalHarnessGlassScene.current
    DisposableEffect(screen, combinedBackdrop) {
        screen?.background = combinedBackdrop
        onDispose { if (screen?.background === combinedBackdrop) screen?.background = null }
    }
    val pack = LocalThemePack.current
    val sparkleLevel = LocalSparkleLevel.current
    val surface = MaterialTheme.colorScheme.surface
    val isAmoled = surface.luminance() < 0.01f
    val isDark = surface.luminance() < 0.5f
    val packAuraActive = pack.gradient != null && !isAmoled
    Box(modifier.background(surface)) {
        Box(Modifier.matchParentSize().recordHarnessGlassScene(wallpaperBackdrop)) {
            if (packAuraActive && bitmap == null) {
                PastelAuraBackdrop(
                    pack = pack,
                    isDark = isDark,
                    animate = sparkleLevel != com.nexochat.an.data.SparkleLevel.OFF,
                    showPattern = sparkleLevel != com.nexochat.an.data.SparkleLevel.OFF,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Crossfade(bitmap, modifier = Modifier.fillMaxSize(), animationSpec = defaultEffectsSpec(), label = "Harness Canvas") { image ->
                if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                    alpha = 1f - settings.dim.takeIf { it.isFinite() }.let { (it ?: .65f).coerceIn(0f, 1f) })
            }
        }
        CompositionLocalProvider(LocalHarnessCanvasVisible provides ((visible && bitmap != null) || packAuraActive),
            LocalHarnessGlassBackdrop provides (combinedBackdrop ?: parentBackdrop)) { content() }
    }
}

@Composable
private fun PastelAuraBackdrop(
    pack: NexoThemePack,
    isDark: Boolean,
    animate: Boolean,
    showPattern: Boolean,
    modifier: Modifier = Modifier,
) {
    val drift = if (animate) {
        val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "auraDrift")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * Math.PI).toFloat(),
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(18_000, easing = androidx.compose.animation.core.LinearEasing),
                repeatMode = androidx.compose.animation.core.RepeatMode.Restart,
            ),
            label = "auraPhase",
        ).value
    } else 0f

    val washColors = remember(pack.id, isDark) {
        val cols = pack.gradient?.colors?.takeIf { it.size >= 2 } ?: listOf(pack.seed, pack.secondary ?: pack.seed)
        val alpha = if (isDark) 0.10f else 0.12f
        cols.map { it.copy(alpha = alpha) }
    }
    val blob1 = pack.seed
    val blob2 = pack.secondary ?: pack.seed
    val blob3 = pack.tertiary ?: pack.secondary ?: pack.seed
    val reusablePath = remember { androidx.compose.ui.graphics.Path() }

    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // 1) Soft overall pastel gradient wash
        drawRect(androidx.compose.ui.graphics.Brush.linearGradient(washColors))

        // 2) Three floating soft radial aura blobs
        val blobAlpha1 = if (isDark) 0.22f else 0.26f
        val blobAlpha2 = if (isDark) 0.17f else 0.22f
        val blobAlpha3 = if (isDark) 0.14f else 0.18f

        val dx1 = kotlin.math.cos(drift) * w * 0.05f
        val dy1 = kotlin.math.sin(drift) * h * 0.03f
        val c1 = androidx.compose.ui.geometry.Offset(w * 0.18f + dx1, h * 0.14f + dy1)
        val r1 = (w.coerceAtLeast(h) * 0.56f).coerceAtLeast(1f)
        drawCircle(
            brush = androidx.compose.ui.graphics.Brush.radialGradient(
                colors = listOf(blob1.copy(alpha = blobAlpha1), androidx.compose.ui.graphics.Color.Transparent),
                center = c1,
                radius = r1,
            ),
            radius = r1,
            center = c1,
        )

        val dx2 = kotlin.math.sin(drift + 1.4f) * w * 0.06f
        val dy2 = kotlin.math.cos(drift + 1.4f) * h * 0.04f
        val c2 = androidx.compose.ui.geometry.Offset(w * 0.88f + dx2, h * 0.34f + dy2)
        val r2 = (w.coerceAtLeast(h) * 0.50f).coerceAtLeast(1f)
        drawCircle(
            brush = androidx.compose.ui.graphics.Brush.radialGradient(
                colors = listOf(blob2.copy(alpha = blobAlpha2), androidx.compose.ui.graphics.Color.Transparent),
                center = c2,
                radius = r2,
            ),
            radius = r2,
            center = c2,
        )

        val dx3 = kotlin.math.cos(drift + 2.8f) * w * 0.05f
        val dy3 = kotlin.math.sin(drift + 2.8f) * h * 0.04f
        val c3 = androidx.compose.ui.geometry.Offset(w * 0.32f + dx3, h * 0.86f + dy3)
        val r3 = (w.coerceAtLeast(h) * 0.48f).coerceAtLeast(1f)
        drawCircle(
            brush = androidx.compose.ui.graphics.Brush.radialGradient(
                colors = listOf(blob3.copy(alpha = blobAlpha3), androidx.compose.ui.graphics.Color.Transparent),
                center = c3,
                radius = r3,
            ),
            radius = r3,
            center = c3,
        )

        // 3) Subtle theme-pack stationery pattern
        if (showPattern && pack.pattern != CanvasPattern.NONE) {
            val patAlpha = if (isDark) 0.065f else 0.075f
            when (pack.pattern) {
                CanvasPattern.DOTS -> {
                    val step = 52.dp.toPx()
                    val r = 2.1.dp.toPx()
                    var row = 0
                    var y = step * 0.5f
                    while (y < h) {
                        var x = if (row % 2 == 0) step * 0.4f else step * 0.9f
                        var col = 0
                        while (x < w) {
                            val tint = if ((row + col) % 2 == 0) blob1 else blob2
                            drawCircle(tint.copy(alpha = patAlpha), radius = r, center = androidx.compose.ui.geometry.Offset(x, y))
                            x += step
                            col++
                        }
                        y += step * 0.88f
                        row++
                    }
                }
                CanvasPattern.STARS -> {
                    val step = 76.dp.toPx()
                    val r = 4.5.dp.toPx()
                    var row = 0
                    var y = step * 0.55f
                    while (y < h) {
                        var x = if (row % 2 == 0) step * 0.45f else step * 0.95f
                        var col = 0
                        while (x < w) {
                            val tint = when ((row + col) % 3) {
                                0 -> blob1
                                1 -> blob2
                                else -> blob3
                            }
                            reusablePath.reset()
                            reusablePath.moveTo(x, y - r)
                            reusablePath.quadraticTo(x, y, x + r, y)
                            reusablePath.quadraticTo(x, y, x, y + r)
                            reusablePath.quadraticTo(x, y, x - r, y)
                            reusablePath.quadraticTo(x, y, x, y - r)
                            reusablePath.close()
                            drawPath(reusablePath, tint.copy(alpha = patAlpha * 1.15f))
                            x += step
                            col++
                        }
                        y += step * 0.92f
                        row++
                    }
                }
                CanvasPattern.WAVES -> {
                    val waveAmp = 14.dp.toPx()
                    val bandGap = h * 0.24f
                    for (band in 0..3) {
                        val baseY = h * 0.16f + band * bandGap
                        val tint = if (band % 2 == 0) blob1 else blob2
                        reusablePath.reset()
                        reusablePath.moveTo(0f, baseY)
                        val segments = 6
                        val segW = w / segments
                        for (s in 0 until segments) {
                            val x0 = s * segW
                            val xMid = x0 + segW * 0.5f
                            val xEnd = x0 + segW
                            val dir = if ((s + band) % 2 == 0) -1f else 1f
                            reusablePath.quadraticTo(xMid, baseY + waveAmp * dir, xEnd, baseY)
                        }
                        drawPath(
                            path = reusablePath,
                            color = tint.copy(alpha = patAlpha * 1.25f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6.dp.toPx()),
                        )
                    }
                }
                CanvasPattern.PETALS -> {
                    val step = 68.dp.toPx()
                    val pw = 6.dp.toPx()
                    val ph = 3.2.dp.toPx()
                    var row = 0
                    var y = step * 0.5f
                    while (y < h) {
                        var x = if (row % 2 == 0) step * 0.45f else step * 0.9f
                        var col = 0
                        while (x < w) {
                            val tint = if ((row + col) % 2 == 0) blob1 else blob2
                            val angle = ((row * 37 + col * 53) % 180).toFloat()
                            rotate(angle, pivot = androidx.compose.ui.geometry.Offset(x, y)) {
                                drawOval(
                                    color = tint.copy(alpha = patAlpha * 1.1f),
                                    topLeft = androidx.compose.ui.geometry.Offset(x - pw * 0.5f, y - ph * 0.5f),
                                    size = androidx.compose.ui.geometry.Size(pw, ph),
                                )
                            }
                            x += step
                            col++
                        }
                        y += step * 0.9f
                        row++
                    }
                }
                CanvasPattern.NONE -> Unit
            }
        }
    }
}

/** Last canvas settings and decoded image, shared by every chat screen in this process. */
internal object HarnessCanvasMemory {
    @Volatile var settings: HarnessCanvasSettings? = null
    private var key: String? = null
    private var image: ImageBitmap? = null
    fun bitmapFor(cacheKey: String?): ImageBitmap? = synchronized(this) { image.takeIf { cacheKey != null && key == cacheKey } }
    fun remember(cacheKey: String?, bitmap: ImageBitmap) = synchronized(this) { key = cacheKey; image = bitmap }
}
