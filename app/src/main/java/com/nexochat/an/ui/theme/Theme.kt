package com.nexochat.an.ui.theme

import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.nexochat.an.data.ProgressBarStyle
import com.nexochat.an.data.SparkleLevel
import com.nexochat.an.data.ThemeMode
import com.nexochat.an.data.ThemePalette

val LocalProgressBarStyle = staticCompositionLocalOf { ProgressBarStyle.SQUIGGLY }

/** Chat density, line spacing and side margin from Appearance settings. */
val LocalChatLayout = androidx.compose.runtime.compositionLocalOf { com.nexochat.an.data.ChatLayoutStyle() }

internal val LocalThemePack = staticCompositionLocalOf { NexoThemePacks.default }
internal val LocalSparkleLevel = staticCompositionLocalOf { SparkleLevel.SUBTLE }

/**
 * App theme: NexoThemePack pastel & gradient presets (defaulting to Peach Candy),
 * optional Material You dynamic color, custom user palettes, and AMOLED mode.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HarnessTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    progressBarStyle: ProgressBarStyle = ProgressBarStyle.SQUIGGLY,
    colorPalette: ThemePalette = ThemePalette.ROSE,
    customPalette: com.nexochat.an.data.CustomThemePalette? = null,
    canvasSeed: Long? = null,
    glassEnabled: Boolean = false,
    liquidGlass: Boolean = false,
    glassTransparency: Float = .5f,
    motionBlurEnabled: Boolean = false,
    motionBlurIntensity: Float = .5f,
    chatLayout: com.nexochat.an.data.ChatLayoutStyle = com.nexochat.an.data.ChatLayoutStyle(),
    themePackId: String? = null,
    sparkleLevel: SparkleLevel = SparkleLevel.SUBTLE,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val context = LocalContext.current
    val resolvedPack = remember(themePackId, colorPalette) {
        NexoThemePacks.resolve(themePackId, colorPalette, explicitPaletteSet = themePackId != null || colorPalette != ThemePalette.BLUE)
    }
    val animatorScale = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
    }
    val effectiveSparkle = if (animatorScale <= 0f) SparkleLevel.OFF else sparkleLevel

    val personal = remember(customPalette, canvasSeed, dark) {
        when {
            canvasSeed != null -> canvasColorScheme(canvasSeed, dark)
            customPalette != null -> customPalette.colorScheme(dark)
            else -> null
        }
    }
    val packScheme = remember(resolvedPack.id, dark) {
        resolvedPack.colorScheme(dark)
    }
    val base = when {
        personal != null -> personal
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        else -> packScheme
    }
    val colorScheme = if (themeMode == ThemeMode.AMOLED) base.amoledSurfaces() else base
    val glass = HarnessGlassStyle(
        HarnessGlassMode.resolve(
            glassEnabled && com.nexochat.an.data.FeatureAvailability.HARNESS_GLASS,
            liquidGlass,
            Build.VERSION.SDK_INT,
        ),
        colorScheme.surface,
        glassTransparency,
    )
    val motionScheme = if (resolvedPack.motion == MotionPreset.BOUNCY && animatorScale > 0f) {
        MotionScheme.expressive()
    } else {
        MotionScheme.standard()
    }
    val shapes = remember(resolvedPack.shapeScale) { scaledShapes(resolvedPack.shapeScale) }

    CompositionLocalProvider(
        LocalStatusColors provides (if (dark) StatusDark else StatusLight),
        LocalProgressBarStyle provides progressBarStyle,
        LocalChatLayout provides chatLayout,
        LocalMotionBlur provides MotionBlurStyle(motionBlurEnabled, motionBlurIntensity),
        LocalThemePack provides resolvedPack,
        LocalSparkleLevel provides effectiveSparkle,
    ) {
        MaterialTheme(
            colorScheme = if (glass.mode == HarnessGlassMode.OFF) colorScheme else colorScheme.copy(
                background = androidx.compose.ui.graphics.Color.Transparent,
                surface = androidx.compose.ui.graphics.Color.Transparent,
            ),
            typography = HarnessTypography,
            shapes = shapes,
            motionScheme = motionScheme,
            content = { HarnessGlassRoot(glass, content) },
        )
    }
}
