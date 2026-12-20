package app.omnisonic.style

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.omnisonic.core.model.style.ColorSource
import app.omnisonic.core.model.style.DarkMode
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleDocument
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlin.math.max
import kotlin.math.min
import org.junit.jupiter.api.Test

/**
 * Contrast and legibility regression (TODO 6c, `docs/omnisonic/style/style-profiles.md`
 * §Contrast): the resolved text roles stay readable in every dark mode, the
 * combined colour-source × dark-mode matrix covers both reader paths without
 * repeating an assertion, and the shield's production consumer — the token-fed
 * [renderPlan] the one `BackdropSurface` calls — raises the scrim for real
 * low-contrast art and composites to the recorded minimum.
 *
 * The shield math itself (`LegibilityShield.scrimAlpha`) is pinned by
 * `StyleTokensTest`; these cases go through the consumer wiring and the
 * resolved tokens, never the helper in isolation.
 */
class ContrastRegressionTest {

    private val art = Color(0xFFB0B0B0)

    private fun document(mode: DarkMode, source: ColorSource = ColorSource.SEED): StyleDocument =
        StyleDocument(id = "contrast-$mode-$source", name = "Contrast ${mode.name}")
            .copy(app = StyleApp(colorSource = source, darkMode = mode))

    private fun resolved(mode: DarkMode, source: ColorSource = ColorSource.SEED): ColorTokens =
        StyleTokenResolver.resolve(
            document(mode, source),
            ColorEnvironment(apiLevel = 31, systemDark = true),
        ).colors

    /**
     * One text role and the surface it is painted on, selected from either reader
     * path: the resolved tokens or the one Material scheme they build.
     */
    private class TextPair(
        val name: String,
        val fromTokens: (ColorTokens) -> Pair<Color, Color>,
        val fromScheme: (ColorScheme) -> Pair<Color, Color>,
    )

    private val textPairs = listOf(
        TextPair("onBackground/background", { it.onBackground to it.background }, { it.onBackground to it.background }),
        TextPair("onSurface/surface", { it.onSurface to it.surface }, { it.onSurface to it.surface }),
        TextPair(
            "onSurface/surfaceContainer",
            { it.onSurface to it.surfaceContainer },
            { it.onSurface to it.surfaceContainer },
        ),
        TextPair(
            "onSurface/surfaceContainerHigh",
            { it.onSurface to it.surfaceContainerHigh },
            { it.onSurface to it.surfaceContainerHigh },
        ),
        TextPair(
            "onSurface/surfaceContainerHighest",
            { it.onSurface to it.surfaceContainerHighest },
            { it.onSurface to it.surfaceContainerHighest },
        ),
        TextPair(
            "onSurfaceVariant/surfaceVariant",
            { it.onSurfaceVariant to it.surfaceVariant },
            { it.onSurfaceVariant to it.surfaceVariant },
        ),
        TextPair(
            "onSurfaceVariant/surfaceContainerHigh",
            { it.onSurfaceVariant to it.surfaceContainerHigh },
            { it.onSurfaceVariant to it.surfaceContainerHigh },
        ),
        TextPair("onPrimary/primary", { it.onPrimary to it.primary }, { it.onPrimary to it.primary }),
        TextPair(
            "onPrimaryContainer/primaryContainer",
            { it.onPrimaryContainer to it.primaryContainer },
            { it.onPrimaryContainer to it.primaryContainer },
        ),
        TextPair("onSecondary/secondary", { it.onSecondary to it.secondary }, { it.onSecondary to it.secondary }),
        TextPair(
            "onSecondaryContainer/secondaryContainer",
            { it.onSecondaryContainer to it.secondaryContainer },
            { it.onSecondaryContainer to it.secondaryContainer },
        ),
        TextPair("onTertiary/tertiary", { it.onTertiary to it.tertiary }, { it.onTertiary to it.tertiary }),
        TextPair(
            "onTertiaryContainer/tertiaryContainer",
            { it.onTertiaryContainer to it.tertiaryContainer },
            { it.onTertiaryContainer to it.tertiaryContainer },
        ),
        TextPair("onError/error", { it.onError to it.error }, { it.onError to it.error }),
        TextPair(
            "onErrorContainer/errorContainer",
            { it.onErrorContainer to it.errorContainer },
            { it.onErrorContainer to it.errorContainer },
        ),
        TextPair(
            "inverseOnSurface/inverseSurface",
            { it.inverseOnSurface to it.inverseSurface },
            { it.inverseOnSurface to it.inverseSurface },
        ),
        TextPair(
            "onCoverPlaceholder/coverPlaceholder",
            { it.onCoverPlaceholder to it.coverPlaceholder },
            { it.onSurfaceVariant to it.surfaceContainerHigh },
        ),
    )

    private fun contrastRatio(first: Color, second: Color): Float {
        val a = first.luminance()
        val b = second.luminance()
        return (max(a, b) + 0.05f) / (min(a, b) + 0.05f)
    }

    private fun assertTextRolesPass(colors: ColorTokens, label: String) {
        for (pair in textPairs) {
            val (text, surface) = pair.fromTokens(colors)
            assertWithMessage("$label ${pair.name}")
                .that(contrastRatio(text, surface))
                .isAtLeast(LegibilityShield.MIN_CONTRAST_RATIO)
        }
    }

    @Test
    fun textRolesMeetTheContrastFloorInAllFourDarkModes() {
        for (mode in DarkMode.entries) {
            assertTextRolesPass(resolved(mode), "seed/$mode")
        }
    }

    @Test
    fun theProductionConsumerRaisedScrimCompositesToTheMinimumContrast() {
        val effects = DefaultStyleTokens.effects.copy(
            backdropStack = BackdropStack(layers = listOf(AlbumArtBackdropLayer(alpha = 1f))),
            backdropOverlayAlpha = 0.1f,
            backdropLegibilityShield = true,
        )
        for (mode in listOf(DarkMode.DARK, DarkMode.BLACK)) {
            val colors = resolved(mode)
            val plan = effects.backdropStack.renderPlan(
                colors = colors,
                effects = effects,
                apiLevel = 34,
                artColor = art,
            )

            // The consumer reads the art luminance and the resolved onBackground text
            // role, so the raised scrim is bigger than the style's manual floor.
            assertWithMessage("$mode scrim").that(plan.legibilityScrimAlpha).isGreaterThan(0.1f)
            val composited = art.luminance() * (1f - plan.legibilityScrimAlpha)
            val contrast = (colors.onBackground.luminance() + 0.05f) / (composited + 0.05f)
            assertWithMessage("$mode composited contrast")
                .that(contrast)
                .isAtLeast(LegibilityShield.MIN_CONTRAST_RATIO)

            // The same consumer honours the style's master switch: the shield is the
            // only thing that raised it above the manual floor.
            val disabled = effects.backdropStack.renderPlan(
                colors = colors,
                effects = effects.copy(backdropLegibilityShield = false),
                apiLevel = 34,
                artColor = art,
            )
            assertThat(disabled.legibilityScrimAlpha).isEqualTo(0.1f)
        }
    }

    @Test
    fun theArtFreeDefaultStackKeepsAZeroScrimInEveryDarkMode() {
        for (mode in DarkMode.entries) {
            val tokens = StyleTokenResolver.resolve(
                document(mode),
                ColorEnvironment(apiLevel = 31, systemDark = true),
            )
            val plan = tokens.effects.backdropStack.renderPlan(
                colors = tokens.colors,
                effects = tokens.effects,
                apiLevel = 34,
            )

            assertWithMessage("$mode default scrim").that(plan.legibilityScrimAlpha).isEqualTo(0f)
            assertWithMessage("$mode default paints").that(plan.paints).isNotEmpty()
        }
    }

    @Test
    fun everyColourSourceByDarkModeCombinationIsVisitedOnceAndBothReaderPathsPass() {
        // One dynamic set the way `:app` supplies one from API 31; the SYSTEM
        // source uses it, the SEED source derives its own roles.
        val dynamic = SystemDynamicSchemes(
            light = lightColorScheme().toColorTokens(dark = false),
            dark = darkColorScheme().toColorTokens(dark = true),
        )
        val environment = ColorEnvironment(apiLevel = 31, systemDark = true, dynamicSchemes = dynamic)
        val combinations = linkedSetOf<String>()

        for (source in ColorSource.entries) {
            for (mode in DarkMode.entries) {
                val app = StyleApp(colorSource = source, darkMode = mode)
                val tokens = StyleTokenResolver.resolve(
                    StyleDocument(id = "matrix", name = "Matrix").copy(app = app),
                    environment,
                )
                val scheme = tokens.colors.toColorScheme()
                val label = "$source/$mode"
                assertThat(combinations.add(label)).isTrue()

                for (pair in textPairs) {
                    // Direct `tokens.colors` readers.
                    val (tokenText, tokenSurface) = pair.fromTokens(tokens.colors)
                    val tokenRatio = contrastRatio(tokenText, tokenSurface)
                    assertWithMessage("$label token ${pair.name}")
                        .that(tokenRatio)
                        .isAtLeast(LegibilityShield.MIN_CONTRAST_RATIO)

                    // Material components read the same roles through the one scheme;
                    // the ratios must agree, so neither path can drift.
                    val (schemeText, schemeSurface) = pair.fromScheme(scheme)
                    val schemeRatio = contrastRatio(schemeText, schemeSurface)
                    assertWithMessage("$label material ${pair.name}")
                        .that(schemeRatio)
                        .isAtLeast(LegibilityShield.MIN_CONTRAST_RATIO)
                    assertWithMessage("$label ${pair.name} parity")
                        .that(schemeRatio)
                        .isEqualTo(tokenRatio)
                }
            }
        }

        // Two sources × four modes, each visited exactly once — no combination is
        // asserted twice and none is skipped.
        assertThat(combinations).hasSize(ColorSource.entries.size * DarkMode.entries.size)
    }
}
