package app.omnisonic.style

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.omnisonic.core.model.style.ColorContrast
import app.omnisonic.core.model.style.ColorPalette
import app.omnisonic.core.model.style.ColorSource
import app.omnisonic.core.model.style.DarkMode
import app.omnisonic.core.model.style.StyleApp
import com.google.common.truth.Truth.assertThat
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeTonalSpot
import java.io.File
import org.junit.jupiter.api.Test

/**
 * Pins the pure colour resolution (TODO 6a, D-88/D-119, `docs/omnisonic/style/style-profiles.md`
 * §Colour source): seed derivation is deterministic across every palette and
 * contrast in both light and dark, `system` follows the supplied environment
 * from API 31 and falls back deterministically below it, and the Android
 * environment is never read inside `:style`.
 */
class ColorSchemeDerivationTest {

    private val styleDir = File("src/main/java/app/omnisonic/style")

    private fun seedApp(
        seedColor: String = "#112233",
        palette: ColorPalette = ColorPalette.TONAL_SPOT,
        contrast: ColorContrast = ColorContrast.STANDARD,
    ): StyleApp = StyleApp(
        colorSource = ColorSource.SEED,
        seedColor = seedColor,
        colorPalette = palette,
        colorContrast = contrast,
    )

    private fun app(mode: DarkMode, source: ColorSource = ColorSource.SEED): StyleApp =
        seedApp().copy(colorSource = source, darkMode = mode)

    @Test
    fun everyPaletteAndContrastResolvesTheLibrarySchemeRoleSetInLightAndDark() {
        val seed = 0xFF112233.toInt()
        for (palette in ColorPalette.entries) {
            for (contrast in ColorContrast.entries) {
                for (dark in listOf(false, true)) {
                    val tokens = ColorSchemeDerivation.tokensFor(seed, palette, contrast, dark)
                    val expected = ColorSchemeDerivation.schemeFor(
                        palette,
                        Hct.fromInt(seed),
                        dark,
                        ColorSchemeDerivation.contrastLevel(contrast),
                    )

                    assertThat(tokens.primary).isEqualTo(androidx.compose.ui.graphics.Color(expected.primary))
                    assertThat(tokens.background)
                        .isEqualTo(androidx.compose.ui.graphics.Color(expected.background))
                    assertThat(tokens.surfaceContainer)
                        .isEqualTo(androidx.compose.ui.graphics.Color(expected.surfaceContainer))
                    assertThat(tokens.progressActive).isEqualTo(tokens.primary)
                    assertThat(tokens.selectedIndicator).isEqualTo(tokens.primary)
                    assertThat(tokens.accentOverrides).isEmpty()
                }
            }
        }
        // Changing the palette or the contrast changes a rendered role. The library
        // legitimately shares a primary between some variants, so the pin is a pair
        // that must differ rather than "all nine are unique".
        val tonal = ColorSchemeDerivation.tokensFor(
            seed, ColorPalette.TONAL_SPOT, ColorContrast.STANDARD, dark = true,
        )
        val vibrant = ColorSchemeDerivation.tokensFor(
            seed, ColorPalette.VIBRANT, ColorContrast.STANDARD, dark = true,
        )
        val monochrome = ColorSchemeDerivation.tokensFor(
            seed, ColorPalette.MONOCHROME, ColorContrast.STANDARD, dark = true,
        )
        assertThat(vibrant.primary).isNotEqualTo(tonal.primary)
        assertThat(monochrome.primary).isNotEqualTo(vibrant.primary)

        val standard = ColorSchemeDerivation.tokensFor(
            seed, ColorPalette.TONAL_SPOT, ColorContrast.STANDARD, dark = true,
        )
        val high = ColorSchemeDerivation.tokensFor(
            seed, ColorPalette.TONAL_SPOT, ColorContrast.HIGH, dark = true,
        )
        assertThat(high.primary).isNotEqualTo(standard.primary)
    }

    @Test
    fun seedDerivationIsDeterministicAcrossRepeatedCalls() {
        val app = seedApp()
        val first = ColorSchemeDerivation.resolve(app, ColorEnvironment(systemDark = true))
        val second = ColorSchemeDerivation.resolve(app, ColorEnvironment(systemDark = true))

        assertThat(second).isEqualTo(first)
        assertThat(ColorSchemeDerivation.resolve(app, ColorEnvironment(systemDark = false)))
            .isEqualTo(ColorSchemeDerivation.resolve(app, ColorEnvironment(systemDark = false)))
        assertThat(ColorSchemeDerivation.resolve(app, ColorEnvironment(systemDark = false)))
            .isNotEqualTo(first)
    }

    @Test
    fun tonalSpotSeedMatchesThePinnedLibraryDirectly() {
        val seed = 0xFF7CC4FF.toInt()
        val scheme = SchemeTonalSpot(Hct.fromInt(seed), true, 0.0)
        val tokens = ColorSchemeDerivation.tokensFor(
            seed,
            ColorPalette.TONAL_SPOT,
            ColorContrast.STANDARD,
            dark = true,
        )

        assertThat(tokens.primary).isEqualTo(androidx.compose.ui.graphics.Color(scheme.primary))
        assertThat(tokens.onPrimary).isEqualTo(androidx.compose.ui.graphics.Color(scheme.onPrimary))
        assertThat(tokens.outline).isEqualTo(androidx.compose.ui.graphics.Color(scheme.outline))
        assertThat(tokens.error).isEqualTo(androidx.compose.ui.graphics.Color(scheme.error))
        assertThat(tokens.coverPlaceholder)
            .isEqualTo(androidx.compose.ui.graphics.Color(scheme.surfaceContainerHigh))
    }

    @Test
    fun systemUsesTheSuppliedDynamicRoleSetFromApi31() {
        val light = ColorSchemeDerivation.tokensFor(
            0xFF7CC4FF.toInt(),
            ColorPalette.TONAL_SPOT,
            ColorContrast.STANDARD,
            dark = false,
        )
        val dark = ColorSchemeDerivation.tokensFor(
            0xFF7CC4FF.toInt(),
            ColorPalette.TONAL_SPOT,
            ColorContrast.STANDARD,
            dark = true,
        )
        val environment = { darkMode: Boolean ->
            ColorEnvironment(
                apiLevel = 31,
                systemDark = darkMode,
                dynamicSchemes = SystemDynamicSchemes(light = light, dark = dark),
            )
        }
        val app = StyleApp(colorSource = ColorSource.SYSTEM)

        assertThat(ColorSchemeDerivation.resolve(app, environment(true))).isEqualTo(dark)
        assertThat(ColorSchemeDerivation.resolve(app, environment(false))).isEqualTo(light)
    }

    @Test
    fun systemBelowApi31FallsBackToTheModeAwareDefaultDeterministically() {
        val dynamic = ColorSchemeDerivation.tokensFor(
            0xFFFF0000.toInt(),
            ColorPalette.VIBRANT,
            ColorContrast.HIGH,
            dark = true,
        )
        val app = StyleApp(colorSource = ColorSource.SYSTEM)
        val below = ColorEnvironment(
            apiLevel = 30,
            systemDark = true,
            dynamicSchemes = SystemDynamicSchemes(light = dynamic, dark = dynamic),
        )

        assertThat(ColorSchemeDerivation.resolve(app, below)).isEqualTo(DefaultStyleTokens.colors)
        assertThat(ColorSchemeDerivation.resolve(app, below.copy(apiLevel = 29)))
            .isEqualTo(DefaultStyleTokens.colors)
        // TODO 6b: the fallback follows the requested mode, so a light system no
        // longer resolves the dark token default on API 29/30.
        assertThat(ColorSchemeDerivation.resolve(app, below.copy(systemDark = false)))
            .isEqualTo(ColorSchemeDerivation.defaultTokens(dark = false))
        assertThat(ColorSchemeDerivation.defaultTokens(dark = false).isDark).isFalse()
    }

    @Test
    fun systemWithoutASuppliedSchemeFallsBackDeterministically() {
        val app = StyleApp(colorSource = ColorSource.SYSTEM)
        val above = ColorEnvironment(apiLevel = 33, systemDark = true)

        assertThat(ColorSchemeDerivation.systemTokens(above)).isNull()
        assertThat(ColorSchemeDerivation.resolve(app, above)).isEqualTo(DefaultStyleTokens.colors)
        assertThat(ColorSchemeDerivation.resolve(app, ColorEnvironment()))
            .isEqualTo(DefaultStyleTokens.colors)
    }

    @Test
    fun anInvalidSeedIsRefusedByTheOneDocumentParser() {
        listOf("", "7CC4FF", "#12345", "#1234567", "#GGGGGG", "#123456789").forEach { invalid ->
            assertThat(ColorSeed.parse(invalid)).isNull()
        }
        assertThat(ColorSeed.parse("#112233")).isEqualTo(0xFF112233.toInt())
        assertThat(ColorSeed.parse("#80112233")).isEqualTo(0x80112233.toInt())
        assertThat(ColorSeed.parse(" #112233 ")).isEqualTo(0xFF112233.toInt())
        assertThat(ColorSeed.format(0xFF112233.toInt())).isEqualTo("#112233")
    }

    @Test
    fun aSeedNeverResolvesToTheUntouchedBasePalette() {
        val app = seedApp()
        val dark = ColorSchemeDerivation.resolve(app, ColorEnvironment(systemDark = true))
        val light = ColorSchemeDerivation.resolve(app, ColorEnvironment(systemDark = false))

        assertThat(dark).isNotEqualTo(DefaultStyleTokens.colors)
        assertThat(light).isNotEqualTo(DefaultStyleTokens.colors)
        assertThat(dark).isNotEqualTo(light)
    }

    @Test
    fun directTokenReadersAndMaterialComponentsResolveTheSameScheme() {
        val tokens = ColorSchemeDerivation.tokensFor(
            0xFF7CC4FF.toInt(),
            ColorPalette.EXPRESSIVE,
            ColorContrast.MEDIUM,
            dark = true,
        )
        val scheme = tokens.toColorScheme()

        // `ColorScheme` compares by identity, so the parity pin is field by field:
        // a direct `tokens.colors` reader and a Material component see one scheme.
        assertThat(tokens.toColorScheme().let { listOf(
            it.primary, it.onPrimary, it.primaryContainer, it.onPrimaryContainer,
            it.secondary, it.onSecondary, it.secondaryContainer, it.onSecondaryContainer,
            it.tertiary, it.onTertiary, it.tertiaryContainer, it.onTertiaryContainer,
            it.background, it.onBackground, it.surface, it.onSurface,
            it.surfaceVariant, it.onSurfaceVariant, it.surfaceTint,
            it.inverseSurface, it.inverseOnSurface, it.inversePrimary,
            it.surfaceDim, it.surfaceBright, it.surfaceContainerLowest,
            it.surfaceContainerLow, it.surfaceContainer, it.surfaceContainerHigh,
            it.surfaceContainerHighest, it.outline, it.outlineVariant,
            it.error, it.onError, it.errorContainer, it.onErrorContainer, it.scrim,
        ) }).containsExactly(
            tokens.primary, tokens.onPrimary, tokens.primaryContainer, tokens.onPrimaryContainer,
            tokens.secondary, tokens.onSecondary, tokens.secondaryContainer,
            tokens.onSecondaryContainer, tokens.tertiary, tokens.onTertiary,
            tokens.tertiaryContainer, tokens.onTertiaryContainer, tokens.background,
            tokens.onBackground, tokens.surface, tokens.onSurface, tokens.surfaceVariant,
            tokens.onSurfaceVariant, tokens.surfaceTint, tokens.inverseSurface,
            tokens.inverseOnSurface, tokens.inversePrimary, tokens.surfaceDim,
            tokens.surfaceBright, tokens.surfaceContainerLowest, tokens.surfaceContainerLow,
            tokens.surfaceContainer, tokens.surfaceContainerHigh,
            tokens.surfaceContainerHighest, tokens.outline, tokens.outlineVariant,
            tokens.error, tokens.onError, tokens.errorContainer, tokens.onErrorContainer,
            tokens.scrim,
        ).inOrder()
    }

    @Test
    fun eachDarkModeResolvesItsExpectedRoleSetAndSchemeMetadata() {
        val environment = ColorEnvironment(apiLevel = 31, systemDark = false)
        val light = ColorSchemeDerivation.resolve(app(DarkMode.LIGHT), environment)
        val dark = ColorSchemeDerivation.resolve(app(DarkMode.DARK), environment)
        val black = ColorSchemeDerivation.resolve(app(DarkMode.BLACK), environment)
        val systemLight = ColorSchemeDerivation.resolve(app(DarkMode.SYSTEM), environment)
        val systemDark = ColorSchemeDerivation.resolve(
            app(DarkMode.SYSTEM),
            environment.copy(systemDark = true),
        )

        assertThat(light.isDark).isFalse()
        assertThat(dark.isDark).isTrue()
        assertThat(black.isDark).isTrue()
        assertThat(systemLight.isDark).isFalse()
        assertThat(systemDark.isDark).isTrue()

        assertThat(light).isEqualTo(ColorSchemeDerivation.seedTokens(seedApp(), dark = false))
        assertThat(dark).isEqualTo(ColorSchemeDerivation.seedTokens(seedApp(), dark = true))
        assertThat(systemLight).isEqualTo(light)
        assertThat(systemDark).isEqualTo(dark)
        assertThat(black).isEqualTo(dark.toAmoled())
        assertThat(black).isNotEqualTo(dark)
        assertThat(dark).isNotEqualTo(light)
    }

    @Test
    fun lightModeResolvesARealLightSchemeNotDarkValues() {
        val light = ColorSchemeDerivation.resolve(
            app(DarkMode.LIGHT),
            ColorEnvironment(systemDark = true),
        )

        assertThat(light.isDark).isFalse()
        assertThat(light.background.luminance()).isGreaterThan(0.5f)
        assertThat(light.surface.luminance()).isGreaterThan(0.5f)
        assertThat(light.onBackground.luminance()).isLessThan(0.5f)
        assertThat(light.onSurface.luminance()).isLessThan(0.5f)
        assertThat(light.background.luminance()).isGreaterThan(light.onBackground.luminance())

        // `ColorScheme` carries no light/dark marker and every role is copied from
        // the tokens, so the builder choice is only observable at the call site:
        // pin that `OmnisonicTheme` branches on the metadata instead of always
        // forcing `darkColorScheme` over light values.
        val themeSource = File(styleDir, "OmnisonicTheme.kt").readText()
        assertThat(themeSource).contains("if (isDark) darkColorScheme() else lightColorScheme()")

        val scheme = light.toColorScheme()
        assertThat(scheme.background).isEqualTo(light.background)
        assertThat(scheme.onBackground).isEqualTo(light.onBackground)
        assertThat(scheme.surface).isEqualTo(light.surface)
        assertThat(scheme.onSurface).isEqualTo(light.onSurface)
        assertThat(scheme.primary).isEqualTo(light.primary)
        assertThat(scheme.surfaceContainerHighest).isEqualTo(light.surfaceContainerHighest)
    }

    @Test
    fun blackModeMapsTheRecordedAmoledSurfaceSet() {
        val environment = ColorEnvironment(apiLevel = 31, systemDark = false)
        val dark = ColorSchemeDerivation.resolve(app(DarkMode.DARK), environment)
        val black = ColorSchemeDerivation.resolve(app(DarkMode.BLACK), environment)

        // The recorded AMOLED set: the base surfaces are pure black.
        assertThat(black.background).isEqualTo(Color.Black)
        assertThat(black.surface).isEqualTo(Color.Black)
        assertThat(black.surfaceDim).isEqualTo(Color.Black)
        assertThat(black.surfaceContainerLowest).isEqualTo(Color.Black)
        assertThat(black.surfaceContainerLow).isEqualTo(Color.Black)
        assertThat(black.nowPlayingBackground).isEqualTo(Color.Black)

        // Elevated containers, text and the app-only roles keep the dark scheme,
        // so hierarchy and the cover placeholder survive.
        assertThat(black.surfaceContainer).isEqualTo(dark.surfaceContainer)
        assertThat(black.surfaceContainerHigh).isEqualTo(dark.surfaceContainerHigh)
        assertThat(black.surfaceContainerHighest).isEqualTo(dark.surfaceContainerHighest)
        assertThat(black.surfaceVariant).isEqualTo(dark.surfaceVariant)
        assertThat(black.surfaceBright).isEqualTo(dark.surfaceBright)
        assertThat(black.onBackground).isEqualTo(dark.onBackground)
        assertThat(black.onSurface).isEqualTo(dark.onSurface)
        assertThat(black.progressTrack).isEqualTo(dark.progressTrack)
        assertThat(black.coverPlaceholder).isEqualTo(dark.coverPlaceholder)
        assertThat(black.isDark).isTrue()

        // Only the recorded surface set differs from `dark`.
        assertThat(
            black.copy(
                background = dark.background,
                surface = dark.surface,
                surfaceDim = dark.surfaceDim,
                surfaceContainerLowest = dark.surfaceContainerLowest,
                surfaceContainerLow = dark.surfaceContainerLow,
                nowPlayingBackground = dark.nowPlayingBackground,
            ),
        ).isEqualTo(dark)
    }

    @Test
    fun explicitDarkModesAreIndependentOfTheSystemTheme() {
        val lightSystem = ColorEnvironment(apiLevel = 31, systemDark = false)
        val darkSystem = lightSystem.copy(systemDark = true)

        for (mode in listOf(DarkMode.LIGHT, DarkMode.DARK, DarkMode.BLACK)) {
            assertThat(ColorSchemeDerivation.resolve(app(mode), lightSystem))
                .isEqualTo(ColorSchemeDerivation.resolve(app(mode), darkSystem))
        }
        assertThat(ColorSchemeDerivation.resolve(app(DarkMode.SYSTEM), lightSystem))
            .isNotEqualTo(ColorSchemeDerivation.resolve(app(DarkMode.SYSTEM), darkSystem))
    }

    @Test
    fun apiFloorMatrixResolvesEveryModeForTheSystemColourSource() {
        val dynamicLight = ColorSchemeDerivation.tokensFor(
            0xFF112233.toInt(),
            ColorPalette.VIBRANT,
            ColorContrast.HIGH,
            dark = false,
        )
        val dynamicDark = ColorSchemeDerivation.tokensFor(
            0xFF112233.toInt(),
            ColorPalette.VIBRANT,
            ColorContrast.HIGH,
            dark = true,
        )
        val schemes = SystemDynamicSchemes(light = dynamicLight, dark = dynamicDark)
        val system = StyleApp(colorSource = ColorSource.SYSTEM)

        for (apiLevel in listOf(29, 30)) {
            val environment = ColorEnvironment(
                apiLevel = apiLevel,
                systemDark = false,
                dynamicSchemes = schemes,
            )
            assertThat(ColorSchemeDerivation.resolve(system.copy(darkMode = DarkMode.LIGHT), environment))
                .isEqualTo(ColorSchemeDerivation.defaultTokens(dark = false))
            assertThat(ColorSchemeDerivation.resolve(system.copy(darkMode = DarkMode.DARK), environment))
                .isEqualTo(ColorSchemeDerivation.defaultTokens(dark = true))
            assertThat(ColorSchemeDerivation.resolve(system.copy(darkMode = DarkMode.BLACK), environment))
                .isEqualTo(ColorSchemeDerivation.defaultTokens(dark = true).toAmoled())
            assertThat(ColorSchemeDerivation.resolve(system.copy(darkMode = DarkMode.SYSTEM), environment))
                .isEqualTo(ColorSchemeDerivation.defaultTokens(dark = false))
            assertThat(
                ColorSchemeDerivation.resolve(
                    system.copy(darkMode = DarkMode.SYSTEM),
                    environment.copy(systemDark = true),
                ),
            ).isEqualTo(ColorSchemeDerivation.defaultTokens(dark = true))
        }

        val atFloor = ColorEnvironment(apiLevel = 31, systemDark = false, dynamicSchemes = schemes)
        assertThat(ColorSchemeDerivation.resolve(system.copy(darkMode = DarkMode.LIGHT), atFloor))
            .isEqualTo(dynamicLight)
        assertThat(ColorSchemeDerivation.resolve(system.copy(darkMode = DarkMode.DARK), atFloor))
            .isEqualTo(dynamicDark)
        assertThat(ColorSchemeDerivation.resolve(system.copy(darkMode = DarkMode.BLACK), atFloor))
            .isEqualTo(dynamicDark.toAmoled())
        assertThat(ColorSchemeDerivation.resolve(system.copy(darkMode = DarkMode.SYSTEM), atFloor))
            .isEqualTo(dynamicLight)
        assertThat(
            ColorSchemeDerivation.resolve(
                system.copy(darkMode = DarkMode.SYSTEM),
                atFloor.copy(systemDark = true),
            ),
        ).isEqualTo(dynamicDark)
    }

    @Test
    fun aSuppliedColorSchemeCarriesItsRequestedModeMetadata() {
        assertThat(
            lightColorScheme(primary = Color(0xFF112233)).toColorTokens(dark = false).isDark,
        ).isFalse()
        assertThat(
            darkColorScheme(primary = Color(0xFF112233)).toColorTokens(dark = true).isDark,
        ).isTrue()
    }

    @Test
    fun noScreenReadsAModeEnum() {
        val screenRoots = listOf(
            File("../feature-settings/src/main/java"),
            File("../feature-library/src/main/java"),
            File("../app/src/main/java"),
        )
        screenRoots.forEach { root -> assertThat(root.isDirectory).isTrue() }

        for (root in screenRoots) {
            root.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { file ->
                    val text = file.readText()
                    assertThat(text).doesNotContain("DarkMode")
                    assertThat(text).doesNotContain("darkMode")
                }
        }
    }

    @Test
    fun theAndroidEnvironmentIsNeverReadInsideTheStyleModule() {
        val forbidden = listOf(
            "android.os.Build",
            "android.content.Context",
            "android.content.res.Configuration",
            "android.content.ComponentCallbacks",
            "android.app.Application",
            "dynamicLightColorScheme",
            "dynamicDarkColorScheme",
        )
        // The colour path is the guard's subject: BackdropSurface legitimately reads
        // the API level for its own render tiers and is not a colour-environment input.
        val colourFiles = listOf(
            "ColorSchemeDerivation.kt",
            "StyleTokenResolver.kt",
            "ProfileStyleTokenSource.kt",
            "StyleTokens.kt",
            "OmnisonicTheme.kt",
        ).map { File(styleDir, it) }
        colourFiles.forEach { file -> assertThat(file.isFile).isTrue() }
        for (file in colourFiles) {
            val text = file.readText()
            for (pattern in forbidden) {
                assertThat(text).doesNotContain(pattern)
            }
        }
    }
}
