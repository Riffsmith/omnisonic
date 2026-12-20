package app.omnisonic.style

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

/**
 * T8R-E2: the shield bound must include the surviving backdrop under SrcOver.
 *
 * `paintedUpperBound` used to return `max(primary * 0.35, surfaceContainerHigh *
 * 0.45)` for a gradient mesh, ignoring that the renderer paints those partially
 * transparent radial sources *over the existing result* at
 * `0.35/0.45 × intensity × alpha`. A source `S` at alpha `a` over backdrop `B`
 * composites to `(1-a)B + aS`, which is above `max(B, aS)`; the numbers below
 * reproduce the audit counterexample through [renderPlan].
 */
class BackdropShieldCompositeBoundTest {

    private val colors = DefaultStyleTokens.colors.copy(
        primary = Color(0xFFBBBBBB),
        surfaceContainerHigh = Color(0xFF0A0A0A),
    )

    private val effects = DefaultStyleTokens.effects.copy(
        // The mesh is an AGSL layer: the conservative AUTO tier would drop it
        // before the bound is computed.
        effectsQuality = EffectsQuality.HIGH,
        backdropLegibilityShield = true,
        backdropOverlayAlpha = 0f,
    )

    private val textLuminance = minOf(colors.onSurface.luminance(), colors.onSurfaceVariant.luminance())

    /** The dimmest text role the player paints, and the ratio the shield targets. */
    private fun requiredScrim(composite: Float, text: Float = textLuminance): Float {
        val target = (text + 0.05f) / LegibilityShield.MIN_CONTRAST_RATIO - 0.05f
        if (target < 0f) return 0f
        if (composite <= target) return 0f
        return 1f - target / composite
    }

    private fun composite(base: Float, source: Float, alpha: Float): Float =
        (1f - alpha) * base + alpha * source

    private fun meshStack(intensity: Float = 1f, alpha: Float = 1f) = BackdropStack(
        layers = listOf(
            AlbumArtBackdropLayer(alpha = 1f),
            GradientMeshBackdropLayer(intensity = intensity, alpha = alpha),
        ),
    )

    /** The renderer's primary-source centre: `0.35 × intensity × alpha` over the art. */
    private fun primaryCentreComposite(base: Float, intensity: Float = 1f, alpha: Float = 1f): Float =
        composite(base, colors.primary.luminance(), 0.35f * intensity * alpha)

    @Test
    fun aTranslucentMeshOverADarkBackdropRaisesTheBoundToItsComposite() {
        val base = 0.2126f
        val plan = meshStack().renderPlan(
            colors = colors,
            effects = effects,
            apiLevel = 34,
            hasArtBitmap = true,
            artLuminanceBound = base,
        )

        // 0.65 × 0.2126 + 0.35 × 0.497 ≈ 0.312, not the old 0.35 × primary ≈ 0.174.
        val actual = primaryCentreComposite(base)
        assertThat(plan.legibilityScrimAlpha).isAtLeast(requiredScrim(actual))
        assertThat(plan.legibilityScrimAlpha)
            .isGreaterThan(requiredScrim(0.35f * colors.primary.luminance()))
    }

    @Test
    fun everyPlayerTextRoleMeetsFourPointFiveOnTheFinalComposite() {
        val base = 0.2126f
        val actual = primaryCentreComposite(base)
        val plan = meshStack().renderPlan(
            colors = colors,
            effects = effects,
            apiLevel = 34,
            hasArtBitmap = true,
            artLuminanceBound = base,
        )
        val painted = actual * (1f - plan.legibilityScrimAlpha)

        for (text in listOf(colors.onSurface, colors.onSurfaceVariant)) {
            val contrast = (text.luminance() + 0.05f) / (painted + 0.05f)
            assertWithMessage("contrast for ${Integer.toHexString(text.value.toInt())}")
                .that(contrast)
                .isAtLeast(LegibilityShield.MIN_CONTRAST_RATIO)
        }
    }

    @Test
    fun aLaterTranslucentLighteningLayerAfterADarkOneIsIncluded() {
        val base = 0.05f
        val stack = BackdropStack(
            layers = listOf(
                AlbumArtBackdropLayer(alpha = 1f),
                GradientBackdropLayer(
                    startColorRole = BackdropColorRole.SURFACE_CONTAINER_HIGH,
                    endColorRole = BackdropColorRole.SURFACE_CONTAINER_HIGH,
                    alpha = 0.5f,
                ),
            ),
        )
        val plan = stack.renderPlan(
            colors = colors.copy(surfaceContainerHigh = Color.White),
            effects = effects,
            apiLevel = 34,
            hasArtBitmap = true,
            artLuminanceBound = base,
        )

        val actual = composite(base, Color.White.luminance(), 0.5f)
        assertThat(plan.legibilityScrimAlpha).isAtLeast(requiredScrim(actual))
    }

    @Test
    fun meshIntensityZeroLeavesTheBackdropBoundUnchanged() {
        val base = 0.2126f
        val lumOnly = BackdropStack(layers = listOf(AlbumArtBackdropLayer(alpha = 1f)))
        val artOnly = lumOnly.renderPlan(
            colors = colors,
            effects = effects,
            apiLevel = 34,
            hasArtBitmap = true,
            artLuminanceBound = base,
        )
        val zeroMesh = meshStack(intensity = 0f).renderPlan(
            colors = colors,
            effects = effects,
            apiLevel = 34,
            hasArtBitmap = true,
            artLuminanceBound = base,
        )

        assertThat(zeroMesh.legibilityScrimAlpha).isEqualTo(artOnly.legibilityScrimAlpha)
    }

    @Test
    fun anOpaqueLighteningLayerStillReachesItsOwnLuminance() {
        val plan = BackdropStack(
            layers = listOf(
                AlbumArtBackdropLayer(alpha = 1f),
                SolidBackdropLayer(colorRole = BackdropColorRole.SURFACE_CONTAINER_HIGH, alpha = 1f),
            ),
        ).renderPlan(
            colors = colors.copy(surfaceContainerHigh = Color.White),
            effects = effects,
            apiLevel = 34,
            hasArtBitmap = true,
            artLuminanceBound = 0.05f,
        )

        val actual = Color.White.luminance()
        assertThat(plan.legibilityScrimAlpha).isAtLeast(requiredScrim(actual))
    }
}
