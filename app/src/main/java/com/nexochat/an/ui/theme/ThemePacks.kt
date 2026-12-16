package com.nexochat.an.ui.theme

import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.materialkolor.dynamicColorScheme
import com.nexochat.an.R
import com.nexochat.an.data.ThemePalette

enum class MotionPreset { BOUNCY, CALM }

enum class GradientKind { LINEAR, RADIAL }

enum class ParticleStyle { NONE, STARS, HEARTS, DOTS }

enum class CanvasPattern { NONE, DOTS, STARS, WAVES, PETALS }

data class GradientSpec(
    val colors: List<Color>,
    val angle: Float = 135f,
    val kind: GradientKind = GradientKind.LINEAR,
)

data class SparkleSpec(
    val borderGradient: GradientSpec? = null,
    val glowColor: Color? = null,
    val glowArcs: Int = 1,
    val particles: ParticleStyle = ParticleStyle.NONE,
)

data class NexoThemePack(
    val id: String,
    @StringRes val nameRes: Int,
    val seed: Color,
    val secondary: Color? = null,
    val tertiary: Color? = null,
    val shapeScale: Float = 1f,
    val motion: MotionPreset = MotionPreset.BOUNCY,
    val pattern: CanvasPattern = CanvasPattern.DOTS,
    val gradient: GradientSpec? = null,
    val sparkle: SparkleSpec? = null,
    val legacyPalette: ThemePalette = ThemePalette.BLUE,
) {
    fun colorScheme(dark: Boolean): ColorScheme {
        val base = dynamicColorScheme(
            seedColor = seed,
            isDark = dark,
            secondary = secondary,
            tertiary = tertiary,
        )
        return if (!dark) {
            // Soft stationery-like pastel tint on surfaces while preserving high contrast ink.
            base.copy(
                background = androidx.compose.ui.graphics.lerp(base.background, seed, 0.035f),
                surface = androidx.compose.ui.graphics.lerp(base.surface, seed, 0.03f),
                surfaceContainerLow = androidx.compose.ui.graphics.lerp(base.surfaceContainerLow, seed, 0.05f),
                surfaceContainer = androidx.compose.ui.graphics.lerp(base.surfaceContainer, seed, 0.06f),
                surfaceContainerHigh = androidx.compose.ui.graphics.lerp(base.surfaceContainerHigh, seed, 0.07f),
            )
        } else {
            // Dreamy tinted night surfaces instead of muddy gray charcoal.
            base.copy(
                background = androidx.compose.ui.graphics.lerp(base.background, seed, 0.08f),
                surface = androidx.compose.ui.graphics.lerp(base.surface, seed, 0.07f),
                surfaceContainerLow = androidx.compose.ui.graphics.lerp(base.surfaceContainerLow, seed, 0.09f),
                surfaceContainer = androidx.compose.ui.graphics.lerp(base.surfaceContainer, seed, 0.11f),
                surfaceContainerHigh = androidx.compose.ui.graphics.lerp(base.surfaceContainerHigh, seed, 0.13f),
            )
        }
    }
}

internal object NexoThemePacks {
    const val DEFAULT_ID = "peach_candy"

    val peachCandy = NexoThemePack(
        id = "peach_candy",
        nameRes = R.string.theme_pack_peach_candy,
        seed = Color(0xFFFF7AA2),
        secondary = Color(0xFFFFB28B),
        tertiary = Color(0xFF9F8CFF),
        pattern = CanvasPattern.DOTS,
        gradient = GradientSpec(listOf(Color(0xFFFF9BB8), Color(0xFFFFD1B8))),
        sparkle = SparkleSpec(
            borderGradient = GradientSpec(listOf(Color(0xFFFF82AA), Color(0xFFFFBE98))),
            glowColor = Color(0xFFFFE5EE),
            glowArcs = 1,
            particles = ParticleStyle.HEARTS,
        ),
        legacyPalette = ThemePalette.ROSE,
    )

    val nexoPastel = NexoThemePack(
        id = "nexo_pastel",
        nameRes = R.string.theme_pack_nexo_pastel,
        seed = Color(0xFF627DFE),
        secondary = Color(0xFF4CE8B8),
        tertiary = Color(0xFFFF8FA3),
        pattern = CanvasPattern.STARS,
        gradient = GradientSpec(listOf(Color(0xFF758EFF), Color(0xFF67E8C3), Color(0xFFFFA8BA))),
        sparkle = SparkleSpec(
            borderGradient = GradientSpec(listOf(Color(0xFF627DFE), Color(0xFF4CE8B8), Color(0xFFFF8FA3))),
            glowColor = Color(0xFFEAF2FF),
            glowArcs = 2,
            particles = ParticleStyle.STARS,
        ),
        legacyPalette = ThemePalette.BLUE,
    )

    val mintSoda = NexoThemePack(
        id = "mint_soda",
        nameRes = R.string.theme_pack_mint_soda,
        seed = Color(0xFF2DC79D),
        secondary = Color(0xFF68B6FF),
        tertiary = Color(0xFFFF98B5),
        pattern = CanvasPattern.WAVES,
        gradient = GradientSpec(listOf(Color(0xFF66E4C2), Color(0xFF9BE7FF))),
        sparkle = SparkleSpec(
            borderGradient = GradientSpec(listOf(Color(0xFF3FD9AE), Color(0xFF72C3FF))),
            glowColor = Color(0xFFE0FFF6),
            glowArcs = 1,
            particles = ParticleStyle.DOTS,
        ),
        legacyPalette = ThemePalette.TEAL,
    )

    val sunshineButter = NexoThemePack(
        id = "sunshine_butter",
        nameRes = R.string.theme_pack_sunshine_butter,
        seed = Color(0xFFF3A712),
        secondary = Color(0xFFFF8D6B),
        tertiary = Color(0xFF6BC4A6),
        pattern = CanvasPattern.STARS,
        gradient = GradientSpec(listOf(Color(0xFFFFD36E), Color(0xFFFFB28A))),
        sparkle = SparkleSpec(
            borderGradient = GradientSpec(listOf(Color(0xFFFFBD3F), Color(0xFFFF9770))),
            glowColor = Color(0xFFFFF7DB),
            glowArcs = 1,
            particles = ParticleStyle.STARS,
        ),
        legacyPalette = ThemePalette.AMBER,
    )

    val lavenderCloud = NexoThemePack(
        id = "lavender_cloud",
        nameRes = R.string.theme_pack_lavender_cloud,
        seed = Color(0xFF8F74F7),
        secondary = Color(0xFFFF8FC1),
        tertiary = Color(0xFF6FD3E6),
        pattern = CanvasPattern.STARS,
        gradient = GradientSpec(listOf(Color(0xFFB5A2FF), Color(0xFFFFB8DA))),
        sparkle = SparkleSpec(
            borderGradient = GradientSpec(listOf(Color(0xFFA089FF), Color(0xFFFF96CA))),
            glowColor = Color(0xFFF2ECFF),
            glowArcs = 2,
            particles = ParticleStyle.STARS,
        ),
        legacyPalette = ThemePalette.LAVENDER,
    )

    val skyCloud = NexoThemePack(
        id = "sky_cloud",
        nameRes = R.string.theme_pack_sky_cloud,
        seed = Color(0xFF3E9FFF),
        secondary = Color(0xFF6AE0D4),
        tertiary = Color(0xFFFFA5C5),
        pattern = CanvasPattern.WAVES,
        gradient = GradientSpec(listOf(Color(0xFF7DC3FF), Color(0xFFAEECFF))),
        sparkle = SparkleSpec(
            borderGradient = GradientSpec(listOf(Color(0xFF55AEFF), Color(0xFF7AE8DC))),
            glowColor = Color(0xFFEAF7FF),
            glowArcs = 1,
            particles = ParticleStyle.DOTS,
        ),
        legacyPalette = ThemePalette.OCEAN,
    )

    val matchaMilk = NexoThemePack(
        id = "matcha_milk",
        nameRes = R.string.theme_pack_matcha_milk,
        seed = Color(0xFF68AD57),
        secondary = Color(0xFFB5D687),
        tertiary = Color(0xFFE29B78),
        pattern = CanvasPattern.PETALS,
        gradient = GradientSpec(listOf(Color(0xFF9CD488), Color(0xFFE5F3CC))),
        sparkle = SparkleSpec(
            borderGradient = GradientSpec(listOf(Color(0xFF7AC069), Color(0xFFC2DE97))),
            glowColor = Color(0xFFF0FAE8),
            glowArcs = 1,
            particles = ParticleStyle.DOTS,
        ),
        legacyPalette = ThemePalette.FOREST,
    )

    val cottonCandy = NexoThemePack(
        id = "cotton_candy",
        nameRes = R.string.theme_pack_cotton_candy,
        seed = Color(0xFFFF79B0),
        secondary = Color(0xFF9E8CFF),
        tertiary = Color(0xFF6FDDF7),
        pattern = CanvasPattern.STARS,
        gradient = GradientSpec(listOf(Color(0xFFFF98C4), Color(0xFFB9A6FF), Color(0xFF8BE2FF))),
        sparkle = SparkleSpec(
            borderGradient = GradientSpec(listOf(Color(0xFFFF82B7), Color(0xFFA794FF), Color(0xFF77DCFA))),
            glowColor = Color(0xFFFFFFFF),
            glowArcs = 2,
            particles = ParticleStyle.STARS,
        ),
        legacyPalette = ThemePalette.ORCHID,
    )

    val auroraGlow = NexoThemePack(
        id = "aurora_glow",
        nameRes = R.string.theme_pack_aurora_glow,
        seed = Color(0xFF2CC5A8),
        secondary = Color(0xFF629EFF),
        tertiary = Color(0xFFB284FF),
        pattern = CanvasPattern.WAVES,
        gradient = GradientSpec(listOf(Color(0xFF5AE2C6), Color(0xFF6EA8FF), Color(0xFFB68EFF))),
        sparkle = SparkleSpec(
            borderGradient = GradientSpec(listOf(Color(0xFF42D8BA), Color(0xFF69A4FF), Color(0xFFB284FF))),
            glowColor = Color(0xFFD8FFF7),
            glowArcs = 2,
            particles = ParticleStyle.STARS,
        ),
        legacyPalette = ThemePalette.INDIGO,
    )

    val sunsetPeach = NexoThemePack(
        id = "sunset_peach",
        nameRes = R.string.theme_pack_sunset_peach,
        seed = Color(0xFFFF7A59),
        secondary = Color(0xFFFF7EB3),
        tertiary = Color(0xFFA78BFF),
        pattern = CanvasPattern.PETALS,
        gradient = GradientSpec(listOf(Color(0xFFFFA57E), Color(0xFFFF86B7), Color(0xFFB59AFF))),
        sparkle = SparkleSpec(
            borderGradient = GradientSpec(listOf(Color(0xFFFF8E6B), Color(0xFFFF7BB1), Color(0xFFA98CFF))),
            glowColor = Color(0xFFFFF2DB),
            glowArcs = 2,
            particles = ParticleStyle.HEARTS,
        ),
        legacyPalette = ThemePalette.CORAL,
    )

    val milkTea = NexoThemePack(
        id = "milk_tea",
        nameRes = R.string.theme_pack_milk_tea,
        seed = Color(0xFFB5865E),
        secondary = Color(0xFFD9AE8B),
        tertiary = Color(0xFF8FB58D),
        shapeScale = 0.9f,
        motion = MotionPreset.CALM,
        pattern = CanvasPattern.DOTS,
        gradient = GradientSpec(listOf(Color(0xFFE7C7AB), Color(0xFFF6E6D4))),
        sparkle = SparkleSpec(
            borderGradient = GradientSpec(listOf(Color(0xFFC89A74), Color(0xFFE7C8AE))),
            glowColor = Color(0xFFFFF4E8),
            glowArcs = 1,
            particles = ParticleStyle.NONE,
        ),
        legacyPalette = ThemePalette.SLATE,
    )

    val starryNight = NexoThemePack(
        id = "starry_night",
        nameRes = R.string.theme_pack_starry_night,
        seed = Color(0xFF7B6AFF),
        secondary = Color(0xFF47B5FF),
        tertiary = Color(0xFFFF72B6),
        pattern = CanvasPattern.STARS,
        gradient = GradientSpec(listOf(Color(0xFF7B6AFF), Color(0xFF569BFF), Color(0xFFFF7DBB))),
        sparkle = SparkleSpec(
            borderGradient = GradientSpec(listOf(Color(0xFF8C7DFF), Color(0xFF5DB9FF), Color(0xFFFF85C0))),
            glowColor = Color(0xFFF5EFFF),
            glowArcs = 2,
            particles = ParticleStyle.STARS,
        ),
        legacyPalette = ThemePalette.LIME,
    )

    val all: List<NexoThemePack> = listOf(
        peachCandy,
        nexoPastel,
        mintSoda,
        sunshineButter,
        lavenderCloud,
        skyCloud,
        matchaMilk,
        cottonCandy,
        auroraGlow,
        sunsetPeach,
        milkTea,
        starryNight,
    )

    val default: NexoThemePack = peachCandy

    fun byId(id: String?): NexoThemePack? = all.firstOrNull { it.id == id }

    fun fromLegacyPalette(palette: ThemePalette): NexoThemePack = when (palette) {
        ThemePalette.BLUE -> nexoPastel
        ThemePalette.OCEAN -> skyCloud
        ThemePalette.INDIGO -> auroraGlow
        ThemePalette.LAVENDER -> lavenderCloud
        ThemePalette.ORCHID -> cottonCandy
        ThemePalette.ROSE -> peachCandy
        ThemePalette.CORAL -> sunsetPeach
        ThemePalette.AMBER -> sunshineButter
        ThemePalette.LIME -> starryNight
        ThemePalette.FOREST -> matchaMilk
        ThemePalette.TEAL -> mintSoda
        ThemePalette.SLATE -> milkTea
    }

    fun resolve(packId: String?, legacyPalette: ThemePalette, explicitPaletteSet: Boolean = false): NexoThemePack =
        byId(packId) ?: if (explicitPaletteSet) fromLegacyPalette(legacyPalette) else default
}
