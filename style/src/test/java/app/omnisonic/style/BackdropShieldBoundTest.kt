package app.omnisonic.style

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * T8E1-004 (plan level): the shield measures the brightest painted region and
 * the dimmest text role the player actually paints, not one dominant tint and
 * `onBackground`.
 */
class BackdropShieldBoundTest {

    private val colors = DefaultStyleTokens.colors.copy(
        onSurface = Color(0xFFEDEAE6),
        onSurfaceVariant = Color(0xFFB0ABA6),
        surfaceContainerHigh = Color.White,
    )

    private val effects = DefaultStyleTokens.effects.copy(
        backdropLegibilityShield = true,
        backdropOverlayAlpha = 0f,
    )

    private fun artStack() = BackdropStack(layers = listOf(AlbumArtBackdropLayer(alpha = 1f)))

    @Test
    fun aBrightRegionBehindTextRaisesTheScrimEvenWhenTheTintIsDark() {
        val stacked = artStack()
        val tintOnly = stacked.renderPlan(
            colors = colors,
            effects = effects,
            apiLevel = 34,
            artColor = Color(0xFF101010),
            hasArtBitmap = true,
            artLuminanceBound = 0.05f,
        )
        val withBrightRegion = stacked.renderPlan(
            colors = colors,
            effects = effects,
            apiLevel = 34,
            artColor = Color(0xFF101010),
            hasArtBitmap = true,
            artLuminanceBound = 0.95f,
        )

        assertThat(withBrightRegion.legibilityScrimAlpha)
            .isGreaterThan(tintOnly.legibilityScrimAlpha)
    }

    @Test
    fun theScrimMeetsEveryTextRoleThePlayerPaints() {
        val plan = artStack().renderPlan(
            colors = colors,
            effects = effects,
            apiLevel = 34,
            artColor = Color(0xFFB0B0B0),
            hasArtBitmap = true,
            artLuminanceBound = 0.9f,
        )
        val composited = 0.9f * (1f - plan.legibilityScrimAlpha)

        for (text in listOf(colors.onSurfaceVariant, colors.onSurface)) {
            val contrast = (text.luminance() + 0.05f) / (composited + 0.05f)
            assertThat(contrast).isAtLeast(LegibilityShield.MIN_CONTRAST_RATIO)
        }
    }

    @Test
    fun aLaterLighteningLayerIsIncludedInTheBound() {
        val artOnly = artStack().renderPlan(
            colors = colors,
            effects = effects,
            apiLevel = 34,
            artColor = Color(0xFF202020),
            hasArtBitmap = true,
            artLuminanceBound = 0.2f,
        )
        val withLightOverlay = BackdropStack(
            layers = listOf(
                AlbumArtBackdropLayer(alpha = 1f),
                SolidBackdropLayer(colorRole = BackdropColorRole.SURFACE_CONTAINER_HIGH, alpha = 1f),
            ),
        ).renderPlan(
            colors = colors,
            effects = effects,
            apiLevel = 34,
            artColor = Color(0xFF202020),
            hasArtBitmap = true,
            artLuminanceBound = 0.2f,
        )

        assertThat(withLightOverlay.legibilityScrimAlpha)
            .isGreaterThan(artOnly.legibilityScrimAlpha)
    }

    @Test
    fun anUnreachableTargetKeepsTheManualFloor() {
        val plan = artStack().renderPlan(
            colors = colors.copy(onSurface = Color(0xFF202020), onSurfaceVariant = Color(0xFF202020)),
            effects = effects.copy(backdropOverlayAlpha = 0.1f),
            apiLevel = 34,
            artColor = Color(0xFFB0B0B0),
            hasArtBitmap = true,
            artLuminanceBound = 0.9f,
        )

        assertThat(plan.legibilityScrimAlpha).isEqualTo(0.1f)
    }

    @Test
    fun anArtFreeStackKeepsAZeroScrim() {
        val plan = DefaultBackdropStacks.SUBTLE.renderPlan(colors, effects, apiLevel = 34)

        assertThat(plan.legibilityScrimAlpha).isEqualTo(0f)
    }
}
