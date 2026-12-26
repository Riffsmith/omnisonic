package app.omnisonic.style

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import app.omnisonic.core.model.style.ColorContrast
import app.omnisonic.core.model.style.ColorPalette
import app.omnisonic.core.model.style.ColorSource
import app.omnisonic.core.model.style.DarkMode
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleColorChoice
import app.omnisonic.core.model.style.StyleColorRole
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeContent
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeFruitSalad
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeRainbow
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant

/**
 * API level from which the platform supplies a system dynamic colour scheme
 * (`docs/omnisonic/style/style-profiles.md` §Colour source, D-88/D-119). Below
 * it, `app.colorSource = system` resolves deterministically to the token/default
 * scheme instead of inventing a partial system scheme.
 */
const val SYSTEM_DYNAMIC_SCHEME_MIN_API: Int = 31

val DefaultColorEnvironment: ColorEnvironment = ColorEnvironment()

/**
 * Everything the colour derivation needs from the host, supplied as a value
 * (D-88; `docs/omnisonic/style/style-profiles.md` §Colour source). `:style`
 * never reads any of it from Android — `:app` owns the observation and passes a
 * snapshot here, so the resolver stays pure and JVM-testable.
 *
 * [apiLevel] decides the below-API-31 `system` fallback, [systemDark] is the
 * host's light/dark state and [dynamicSchemes] carries the optional system
 * dynamic role sets from API 31. A default value is the deterministic
 * environment of "no host information": below the API floor, system-dark.
 */
@Immutable
data class ColorEnvironment(
    val apiLevel: Int = 0,
    val systemDark: Boolean = true,
    val dynamicSchemes: SystemDynamicSchemes = SystemDynamicSchemes(),
)

/**
 * The host's optional system dynamic scheme, as explicit resolved role sets. A
 * `null` set means the platform could not supply one (below API 31, or a device
 * without a usable wallpaper), and that is not an error: [ColorEnvironment]
 * falls back deterministically.
 */
@Immutable
data class SystemDynamicSchemes(
    val light: ColorTokens? = null,
    val dark: ColorTokens? = null,
) {
    fun forDark(dark: Boolean): ColorTokens? = if (dark) this.dark else light

    val isEmpty: Boolean get() = light == null && dark == null
}

/**
 * The documented seed grammar and its one parser (`style-schema.md` §1.2,
 * `StyleSectionDecoders.seedColorPattern`): `#RRGGBB` or `#AARRGGBB`, case
 * insensitive. It is the single validator behind both the resolver's defensive
 * fallback and the editor's `app.seedColor` refusal, so the two can never
 * disagree about what a valid seed is.
 */
object ColorSeed {

    val pattern: Regex = Regex("^#(?:[0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$")

    /** The ARGB int a document seed denotes, or `null` when it is not that grammar. */
    fun parse(text: String): Int? {
        val trimmed = text.trim()
        if (!pattern.matches(trimmed)) return null
        val hex = trimmed.substring(1)
        val value = hex.toLong(16)
        return if (hex.length == 6) (0xFF000000L or value).toInt() else value.toInt()
    }

    /** The `#RRGGBB` display form of an ARGB colour (alpha is not part of the seed UI). */
    fun format(argb: Int): String = "#%06X".format(argb and 0xFFFFFF)
}

/**
 * Maps a document colour choice onto a resolved role colour; a portable
 * `#RRGGBB` / `#AARRGGBB` custom value parses through the same grammar as the
 * seed colour, and an unparseable value falls back deterministically.
 */
fun resolveStyleColorChoice(choice: StyleColorChoice, colors: ColorTokens): Color = when (choice.role) {
    StyleColorRole.ON_SURFACE -> colors.onSurface
    StyleColorRole.ON_SURFACE_VARIANT -> colors.onSurfaceVariant
    StyleColorRole.PRIMARY -> colors.primary
    StyleColorRole.SECONDARY -> colors.secondary
    StyleColorRole.TERTIARY -> colors.tertiary
    StyleColorRole.ERROR -> colors.error
    StyleColorRole.CUSTOM -> choice.customHex?.trim()?.takeIf(ColorSeed.pattern::matches)?.let(::parseColorHex)
        ?: colors.onSurface
}

private fun parseColorHex(hex: String): Color {
    val digits = hex.substring(1)
    val value = digits.toLong(16)
    val argb = if (digits.length == 6) (0xFF000000L or value).toInt() else value.toInt()
    return Color(argb)
}

/**
 * Pure colour resolution (TODO 6a/6b, D-88/D-119/D-13). Given the document's
 * colour fields and an explicit [ColorEnvironment], it always yields one
 * [ColorTokens]:
 *
 * - `app.darkMode` selects the requested light/dark independently of the
 *   system theme: `light` forces light, `dark` forces dark, `black` forces dark
 *   and then maps the AMOLED base-surface set, and `system` follows
 *   `environment.systemDark`;
 * - `system` uses the host's light/dark dynamic role set from API 31 on; below
 *   the API floor (or when the host supplied none) it uses the deterministic
 *   token/default scheme **for the requested mode** (Q11 = A);
 * - `seed` derives light or dark role sets from `app.seedColor` through the
 *   pinned `material-color-utilities` scheme for `app.colorPalette` and
 *   `app.colorContrast`. An unparseable seed cannot reach here (the decoder
 *   rejects it first), and the defensive fallback is still deterministic.
 */
object ColorSchemeDerivation {

    fun resolve(app: StyleApp, environment: ColorEnvironment): ColorTokens {
        val dark = requestedDark(app.darkMode, environment)
        val resolved = when (app.colorSource) {
            ColorSource.SYSTEM -> systemTokens(environment, dark) ?: defaultTokens(dark)
            ColorSource.SEED -> seedTokens(app, dark)
        }
        return if (app.darkMode == DarkMode.BLACK) resolved.toAmoled() else resolved
    }

    /**
     * The light/dark the document asks for (TODO 6b). Only `system` consults the
     * host; `light`, `dark` and `black` are independent of the system theme.
     */
    fun requestedDark(mode: DarkMode, environment: ColorEnvironment): Boolean = when (mode) {
        DarkMode.SYSTEM -> environment.systemDark
        DarkMode.LIGHT -> false
        DarkMode.DARK, DarkMode.BLACK -> true
    }

    /** The system dynamic role set for [dark], or `null` when the fallback applies. */
    fun systemTokens(
        environment: ColorEnvironment,
        dark: Boolean = environment.systemDark,
    ): ColorTokens? {
        if (environment.apiLevel < SYSTEM_DYNAMIC_SCHEME_MIN_API) return null
        return environment.dynamicSchemes.forDark(dark)
    }

    /**
     * The deterministic below-API-31 `system` fallback for [dark]: the shipped
     * dark token default, or the pinned library's light scheme from the default
     * seed. Both are pure and environment-independent, so API 29/30 resolves the
     * same roles every time.
     */
    fun defaultTokens(dark: Boolean): ColorTokens =
        if (dark) DefaultStyleTokens.colors else defaultLightTokens

    /** Derives the seed scheme for the document's palette/contrast in [dark]. */
    fun seedTokens(app: StyleApp, dark: Boolean): ColorTokens {
        val seed = ColorSeed.parse(app.seedColor) ?: DEFAULT_SEED_ARGB
        return tokensFor(seed, app.colorPalette, app.colorContrast, dark)
    }

    fun tokensFor(
        seedArgb: Int,
        palette: ColorPalette,
        contrast: ColorContrast,
        dark: Boolean,
    ): ColorTokens = schemeFor(palette, Hct.fromInt(seedArgb), dark, contrastLevel(contrast))
        .toColorTokens()

    fun contrastLevel(contrast: ColorContrast): Double = when (contrast) {
        ColorContrast.STANDARD -> 0.0
        ColorContrast.MEDIUM -> 0.5
        ColorContrast.HIGH -> 1.0
    }

    fun schemeFor(
        palette: ColorPalette,
        source: Hct,
        dark: Boolean,
        contrastLevel: Double,
    ): DynamicScheme = when (palette) {
        ColorPalette.TONAL_SPOT -> SchemeTonalSpot(source, dark, contrastLevel)
        ColorPalette.NEUTRAL -> SchemeNeutral(source, dark, contrastLevel)
        ColorPalette.VIBRANT -> SchemeVibrant(source, dark, contrastLevel)
        ColorPalette.EXPRESSIVE -> SchemeExpressive(source, dark, contrastLevel)
        ColorPalette.RAINBOW -> SchemeRainbow(source, dark, contrastLevel)
        ColorPalette.FRUIT_SALAD -> SchemeFruitSalad(source, dark, contrastLevel)
        ColorPalette.MONOCHROME -> SchemeMonochrome(source, dark, contrastLevel)
        ColorPalette.FIDELITY -> SchemeFidelity(source, dark, contrastLevel)
        ColorPalette.CONTENT -> SchemeContent(source, dark, contrastLevel)
    }

    private val DEFAULT_SEED_ARGB: Int =
        requireNotNull(ColorSeed.parse(StyleApp.DEFAULT_SEED_COLOR)) {
            "the documented default seed must match the seed grammar"
        }

    private val defaultLightTokens: ColorTokens by lazy {
        tokensFor(
            DEFAULT_SEED_ARGB,
            ColorPalette.TONAL_SPOT,
            ColorContrast.STANDARD,
            dark = false,
        )
    }
}

/**
 * The recorded AMOLED surface set (TODO 6b, D-13; `style-profiles.md` §Dark
 * mode): `black` keeps the dark scheme's text/container roles and flattens the
 * base surfaces to pure black. Elevated containers (`surfaceContainer`,
 * `surfaceContainerHigh`, `surfaceContainerHighest`, `surfaceVariant`,
 * `surfaceBright`) and the app-only placeholder/progress roles stay as derived,
 * so elevation, the cover placeholder and the legibility shield still have a
 * visible surface to sit on.
 */
fun ColorTokens.toAmoled(): ColorTokens = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color.Black,
    nowPlayingBackground = Color.Black,
    isDark = true,
)

/**
 * Maps a derived scheme's Material roles onto [ColorTokens]. The extra tokens
 * Material has no named role for are derived from one role each, so a scheme is
 * never partly Material and partly the base palette.
 */
fun DynamicScheme.toColorTokens(): ColorTokens = ColorTokens(
    primary = Color(primary),
    onPrimary = Color(onPrimary),
    primaryContainer = Color(primaryContainer),
    onPrimaryContainer = Color(onPrimaryContainer),
    secondary = Color(secondary),
    onSecondary = Color(onSecondary),
    secondaryContainer = Color(secondaryContainer),
    onSecondaryContainer = Color(onSecondaryContainer),
    tertiary = Color(tertiary),
    onTertiary = Color(onTertiary),
    tertiaryContainer = Color(tertiaryContainer),
    onTertiaryContainer = Color(onTertiaryContainer),
    background = Color(background),
    onBackground = Color(onBackground),
    surface = Color(surface),
    onSurface = Color(onSurface),
    surfaceVariant = Color(surfaceVariant),
    onSurfaceVariant = Color(onSurfaceVariant),
    surfaceTint = Color(surfaceTint),
    inverseSurface = Color(inverseSurface),
    inverseOnSurface = Color(inverseOnSurface),
    inversePrimary = Color(inversePrimary),
    surfaceDim = Color(surfaceDim),
    surfaceBright = Color(surfaceBright),
    surfaceContainerLowest = Color(surfaceContainerLowest),
    surfaceContainerLow = Color(surfaceContainerLow),
    surfaceContainer = Color(surfaceContainer),
    surfaceContainerHigh = Color(surfaceContainerHigh),
    surfaceContainerHighest = Color(surfaceContainerHighest),
    outline = Color(outline),
    outlineVariant = Color(outlineVariant),
    error = Color(error),
    onError = Color(onError),
    errorContainer = Color(errorContainer),
    onErrorContainer = Color(onErrorContainer),
    scrim = Color(scrim),
    coverPlaceholder = Color(surfaceContainerHigh),
    onCoverPlaceholder = Color(onSurfaceVariant),
    progressTrack = Color(surfaceContainerHighest),
    progressActive = Color(primary),
    nowPlayingBackground = Color(surfaceContainerLow),
    selectedIndicator = Color(primary),
    isDark = this.isDark,
)

/**
 * Maps a Material [ColorScheme] supplied by `:app` onto the app's colour tokens.
 * [dark] is required because `ColorScheme` carries no light/dark marker; the
 * caller (the one host reader) knows which platform scheme it requested.
 */
fun ColorScheme.toColorTokens(dark: Boolean): ColorTokens = ColorTokens(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = secondary,
    onSecondary = onSecondary,
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = onSecondaryContainer,
    tertiary = tertiary,
    onTertiary = onTertiary,
    tertiaryContainer = tertiaryContainer,
    onTertiaryContainer = onTertiaryContainer,
    background = background,
    onBackground = onBackground,
    surface = surface,
    onSurface = onSurface,
    surfaceVariant = surfaceVariant,
    onSurfaceVariant = onSurfaceVariant,
    surfaceTint = surfaceTint,
    inverseSurface = inverseSurface,
    inverseOnSurface = inverseOnSurface,
    inversePrimary = inversePrimary,
    surfaceDim = surfaceDim,
    surfaceBright = surfaceBright,
    surfaceContainerLowest = surfaceContainerLowest,
    surfaceContainerLow = surfaceContainerLow,
    surfaceContainer = surfaceContainer,
    surfaceContainerHigh = surfaceContainerHigh,
    surfaceContainerHighest = surfaceContainerHighest,
    outline = outline,
    outlineVariant = outlineVariant,
    error = error,
    onError = onError,
    errorContainer = errorContainer,
    onErrorContainer = onErrorContainer,
    scrim = scrim,
    coverPlaceholder = surfaceContainerHigh,
    onCoverPlaceholder = onSurfaceVariant,
    progressTrack = surfaceContainerHighest,
    progressActive = primary,
    nowPlayingBackground = surfaceContainerLow,
    selectedIndicator = primary,
    isDark = dark,
)
