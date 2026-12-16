package com.nexochat.an.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexochat.an.R
import com.nexochat.an.data.SparkleLevel
import com.nexochat.an.data.ThemeMode
import com.nexochat.an.data.ThemePalette
import com.nexochat.an.ui.theme.NexoThemePack
import com.nexochat.an.ui.theme.NexoThemePacks
import com.nexochat.an.ui.theme.amoledSurfaces
import com.nexochat.an.ui.theme.colorScheme
import com.nexochat.an.ui.theme.expressiveEffectsSpec
import com.nexochat.an.ui.theme.expressiveSpatialSpec

@Composable
internal fun ThemeColorSection(
    palette: ThemePalette,
    useWallpaper: Boolean,
    themeMode: ThemeMode,
    onWallpaperChange: (Boolean) -> Unit,
    onPaletteChange: (ThemePalette) -> Unit,
    presetActive: Boolean = true,
    activePackId: String? = null,
    onPackChange: ((NexoThemePack) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .5f
    val wallpaperAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val context = LocalContext.current
    val wallpaper = if (wallpaperAvailable) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else palette.colorScheme(dark)
    val selectedPackId = remember(activePackId, palette) {
        NexoThemePacks.resolve(activePackId, palette, explicitPaletteSet = activePackId != null || palette != ThemePalette.BLUE).id
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .settingsAnchor(R.string.theme_wallpaper_colors)
                .toggleable(
                    value = useWallpaper && wallpaperAvailable,
                    enabled = wallpaperAvailable,
                    role = Role.Switch,
                    onValueChange = onWallpaperChange,
                )
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PaletteSwatch(wallpaper, Modifier.size(42.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.theme_wallpaper_colors), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(if (wallpaperAvailable) R.string.theme_wallpaper_hint else R.string.theme_wallpaper_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Switch(checked = useWallpaper && wallpaperAvailable, onCheckedChange = null, enabled = wallpaperAvailable)
        }

        Column(Modifier.fillMaxWidth().settingsAnchor(R.string.theme_color_palette), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.theme_color_palette), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.theme_color_hint), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth < 340.dp || LocalDensity.current.fontScale > 1.25f) 2 else 3
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                NexoThemePacks.all.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { pack ->
                            val scheme = remember(pack.id, dark, themeMode) {
                                pack.colorScheme(dark).let { if (themeMode == ThemeMode.AMOLED) it.amoledSurfaces() else it }
                            }
                            val isSelected = presetActive &&
                                selectedPackId == pack.id &&
                                (!useWallpaper || !wallpaperAvailable)
                            ThemePackPreviewCard(
                                pack = pack,
                                scheme = scheme,
                                selected = isSelected,
                                onClick = {
                                    if (onPackChange != null) onPackChange(pack)
                                    else onPaletteChange(pack.legacyPalette)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemePackPreviewCard(
    pack: NexoThemePack,
    scheme: ColorScheme,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val border by animateColorAsState(
        if (selected) scheme.primary else colors.outlineVariant.copy(alpha = .45f),
        expressiveEffectsSpec(),
        label = "Pack border",
    )
    val background by animateColorAsState(
        if (selected) scheme.secondaryContainer.copy(alpha = 0.55f) else colors.surfaceContainerLow,
        expressiveEffectsSpec(),
        label = "Pack background",
    )
    val corner by animateDpAsState(if (selected) 26.dp else 20.dp, expressiveSpatialSpec(), label = "Pack corner")
    val previewShape = RoundedCornerShape(14.dp)
    val gradientColors = pack.gradient?.colors?.takeIf { it.size >= 2 }

    Surface(
        modifier = modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(corner),
        color = background,
        border = BorderStroke(if (selected) 2.dp else 1.dp, border),
    ) {
        Column(
            Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clip(previewShape)
                    .background(scheme.surface)
                    .then(
                        if (gradientColors != null) {
                            Modifier.background(Brush.linearGradient(gradientColors.map { it.copy(alpha = 0.18f) }))
                        } else Modifier,
                    )
                    .padding(7.dp),
            ) {
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Mini assistant line
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(scheme.primary))
                        Box(
                            Modifier
                                .width(28.dp)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(scheme.surfaceContainerHigh),
                        )
                    }
                    // Mini user bubble with pack accent / gradient
                    Box(
                        Modifier
                            .align(Alignment.End)
                            .width(34.dp)
                            .height(13.dp)
                            .clip(RoundedCornerShape(8.dp, 8.dp, 3.dp, 8.dp))
                            .then(
                                if (gradientColors != null) Modifier.background(Brush.linearGradient(gradientColors))
                                else Modifier.background(scheme.primaryContainer),
                            ),
                    )
                    // Mini composer pill
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(scheme.surfaceContainerHighest),
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    selected,
                    enter = fadeIn() + scaleIn(expressiveSpatialSpec()),
                    exit = fadeOut() + scaleOut(expressiveSpatialSpec()),
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    Surface(shape = CircleShape, color = scheme.primary, contentColor = scheme.onPrimary) {
                        Icon(Icons.Rounded.Check, null, Modifier.padding(3.dp).size(12.dp))
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (pack.sparkle != null) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (selected) scheme.primary else colors.onSurfaceVariant,
                        modifier = Modifier.size(12.dp),
                    )
                }
                Text(
                    stringResource(pack.nameRes),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun SparkleLevelSection(
    selected: SparkleLevel,
    onSelect: (SparkleLevel) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.theme_sparkle_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.theme_sparkle_hint),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        Row(
            Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SparkleLevel.entries.forEach { level ->
                val isSelected = selected == level
                val labelRes = when (level) {
                    SparkleLevel.OFF -> R.string.theme_sparkle_off
                    SparkleLevel.SUBTLE -> R.string.theme_sparkle_subtle
                    SparkleLevel.FULL -> R.string.theme_sparkle_full
                }
                val bg by animateColorAsState(
                    if (isSelected) colors.primaryContainer else colors.surfaceContainerLow,
                    expressiveEffectsSpec(),
                    label = "SparkleBg",
                )
                val border by animateColorAsState(
                    if (isSelected) colors.primary else colors.outlineVariant.copy(alpha = 0.5f),
                    expressiveEffectsSpec(),
                    label = "SparkleBorder",
                )
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(level) },
                    shape = RoundedCornerShape(16.dp),
                    color = bg,
                    border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, border),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
                        Text(
                            stringResource(labelRes),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PaletteSwatch(scheme: ColorScheme, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawArc(scheme.primary, 180f, 180f, useCenter = true)
        drawArc(scheme.secondaryContainer, 0f, 90f, useCenter = true)
        drawArc(scheme.tertiary, 90f, 90f, useCenter = true)
    }
}

internal fun ThemePalette.labelRes(): Int = when (this) {
    ThemePalette.BLUE -> R.string.theme_palette_blue
    ThemePalette.OCEAN -> R.string.theme_palette_ocean
    ThemePalette.INDIGO -> R.string.theme_palette_indigo
    ThemePalette.LAVENDER -> R.string.theme_palette_lavender
    ThemePalette.ORCHID -> R.string.theme_palette_orchid
    ThemePalette.ROSE -> R.string.theme_palette_rose
    ThemePalette.CORAL -> R.string.theme_palette_coral
    ThemePalette.AMBER -> R.string.theme_palette_amber
    ThemePalette.LIME -> R.string.theme_palette_lime
    ThemePalette.FOREST -> R.string.theme_palette_forest
    ThemePalette.TEAL -> R.string.theme_palette_teal
    ThemePalette.SLATE -> R.string.theme_palette_slate
}

