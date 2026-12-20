package app.omnisonic.style

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * Pins the executable backdrop contract (D-101): every layer a plan keeps has a
 * paint source, dropped layers are reported, and the art-free default stack
 * stays honouring the same paints it always did.
 */
class BackdropRenderPlanTest {

    private fun stack(vararg layers: BackdropLayer, scope: BackdropScope = BackdropScope.NOW_PLAYING) =
        BackdropStack(scope = scope, layers = layers.toList())

    @Test
    fun theDefaultStackKeepsItsExistingSolidAndGradientPaints() {
        val plan = DefaultBackdropStacks.SUBTLE.renderPlan(EffectsQuality.HIGH, apiLevel = 34)

        assertThat(plan.scope).isEqualTo(BackdropScope.NOW_PLAYING)
        assertThat(plan.paints.map { it.source })
            .containsExactly(BackdropPaintSource.SOLID, BackdropPaintSource.GRADIENT)
            .inOrder()
        assertThat(plan.unsupported).isEmpty()
        assertThat(plan.legibilityScrimAlpha).isEqualTo(0f)
        assertThat(plan.fullBleed).isFalse()
    }

    @Test
    fun albumArtResolvesToBitmapColourOrItsDocumentedPlaceholder() {
        val art = stack(AlbumArtBackdropLayer())

        assertThat(art.renderPlan(EffectsQuality.HIGH, 34, hasArtBitmap = true).paints.single().source)
            .isEqualTo(BackdropPaintSource.ART_BITMAP)
        assertThat(art.renderPlan(EffectsQuality.HIGH, 34, artColor = Color.Red).paints.single().source)
            .isEqualTo(BackdropPaintSource.ART_COLOUR)
        assertThat(art.renderPlan(EffectsQuality.HIGH, 34).paints.single().source)
            .isEqualTo(BackdropPaintSource.ART_PLACEHOLDER)
    }


    @Test
    fun everySupportedLayerPaintsInStackOrder() {
        val all = stack(
            AlbumArtBackdropLayer(),
            BlurBackdropLayer(radiusDp = 24.dp),
            SolidBackdropLayer(colorRole = BackdropColorRole.SCRIM, alpha = 0.4f),
            GrainBackdropLayer(),
            VignetteBackdropLayer(),
            GradientMeshBackdropLayer(),
        )

        val plan = all.renderPlan(EffectsQuality.HIGH, apiLevel = 34, artColor = Color.Blue)

        assertThat(plan.paints.map { it.source }).containsExactly(
            BackdropPaintSource.ART_COLOUR,
            BackdropPaintSource.BLUR_OVER_PRECEDING,
            BackdropPaintSource.SOLID,
            BackdropPaintSource.GRAIN,
            BackdropPaintSource.VIGNETTE,
            BackdropPaintSource.GRADIENT_MESH,
        ).inOrder()
        assertThat(plan.unsupported).isEmpty()
    }

    @Test
    fun blurComposesOverExactlyThePaintsBeforeIt() {
        val plan = stack(
            AlbumArtBackdropLayer(),
            BlurBackdropLayer(),
            GradientBackdropLayer(),
        ).renderPlan(EffectsQuality.HIGH, apiLevel = 34, artColor = Color.Red)

        val blur = plan.paints[1]
        assertThat(blur.source).isEqualTo(BackdropPaintSource.BLUR_OVER_PRECEDING)
        assertThat(blur.blursPrecedingLayers).isEqualTo(1)
    }

    @Test
    fun qualityTierAndApiFloorDegradeAndReportTheDroppedLayers() {
        val all = stack(
            AlbumArtBackdropLayer(),
            BlurBackdropLayer(),
            GrainBackdropLayer(),
            VignetteBackdropLayer(),
            GradientMeshBackdropLayer(),
        )

        val low = all.renderPlan(EffectsQuality.LOW, apiLevel = 34, artColor = Color.Red)
        assertThat(low.paints.map { it.layer.type }).containsExactly(
            BackdropLayerType.ALBUM_ART,
            BackdropLayerType.BLUR,
        ).inOrder()
        assertThat(low.unsupported.map { it.type }).containsExactly(
            BackdropLayerType.GRAIN,
            BackdropLayerType.VIGNETTE,
            BackdropLayerType.GRADIENT_MESH,
        )

        val floor29 = all.renderPlan(EffectsQuality.HIGH, apiLevel = 29, artColor = Color.Red)
        assertThat(floor29.paints.map { it.layer.type }).containsExactly(BackdropLayerType.ALBUM_ART)
        assertThat(floor29.unsupported.map { it.type }).containsExactly(
            BackdropLayerType.BLUR,
            BackdropLayerType.GRAIN,
            BackdropLayerType.VIGNETTE,
            BackdropLayerType.GRADIENT_MESH,
        )

        val floor31 = all.renderPlan(EffectsQuality.HIGH, apiLevel = 31, artColor = Color.Red)
        assertThat(floor31.paints.map { it.layer.type }).containsExactly(
            BackdropLayerType.ALBUM_ART,
            BackdropLayerType.BLUR,
        ).inOrder()
        assertThat(floor31.unsupported.map { it.type }).containsExactly(
            BackdropLayerType.GRAIN,
            BackdropLayerType.VIGNETTE,
            BackdropLayerType.GRADIENT_MESH,
        )
    }

    @Test
    fun aBlurWithNothingToCompositeIsReportedUnsupportedRatherThanSkipped() {
        val plan = stack(BlurBackdropLayer(), SolidBackdropLayer())
            .renderPlan(EffectsQuality.HIGH, apiLevel = 34)

        assertThat(plan.paints.map { it.source }).containsExactly(BackdropPaintSource.SOLID)
        assertThat(plan.unsupported.single()).isInstanceOf(BlurBackdropLayer::class.java)
    }

    @Test
    fun theLegibilityShieldOnlyRaisesTheScrimOnArtBearingStacks() {
        val art = stack(AlbumArtBackdropLayer())
        val manual = 0.2f
        val backdrop = 0.69f

        val disabled = art.renderPlan(
            EffectsQuality.HIGH,
            34,
            artColor = Color(0xFFB0B0B0),
            backdropLuminance = backdrop,
            textLuminance = 0.95f,
            manualScrimAlpha = manual,
            autoShieldEnabled = false,
        )
        assertThat(disabled.legibilityScrimAlpha).isEqualTo(manual)

        val enabled = art.renderPlan(
            EffectsQuality.HIGH,
            34,
            artColor = Color(0xFFB0B0B0),
            backdropLuminance = backdrop,
            textLuminance = 0.95f,
            manualScrimAlpha = manual,
            autoShieldEnabled = true,
        )
        assertThat(enabled.legibilityScrimAlpha).isGreaterThan(manual)
        assertShieldReachesTheRatio(enabled, backdrop, 0.95f, manual)

        // A black scrim only darkens, so a text role darker than bright art is
        // rescued the same way: the raised scrim takes the backdrop below the
        // text luminance. That costs a near-full scrim — the contract is the
        // ratio, not the surviving artwork (T8E1-004).
        val darkText = art.renderPlan(
            EffectsQuality.HIGH,
            34,
            artColor = Color(0xFFB0B0B0),
            backdropLuminance = backdrop,
            textLuminance = 0.2f,
            manualScrimAlpha = manual,
            autoShieldEnabled = true,
        )
        assertShieldReachesTheRatio(darkText, backdrop, 0.2f, manual)

        // No alpha reaches 4.5:1 for a text role this dim, so the shield keeps the
        // manual floor instead of darkening the backdrop for a ratio it misses.
        val unreachable = art.renderPlan(
            EffectsQuality.HIGH,
            34,
            artColor = Color(0xFFB0B0B0),
            backdropLuminance = backdrop,
            textLuminance = 0.05f,
            manualScrimAlpha = manual,
            autoShieldEnabled = true,
        )
        assertThat(unreachable.legibilityScrimAlpha).isEqualTo(manual)
    }

    private fun assertShieldReachesTheRatio(
        plan: BackdropRenderPlan,
        backdropLuminance: Float,
        textLuminance: Float,
        manualScrimAlpha: Float,
    ) {
        val alpha = plan.legibilityScrimAlpha
        assertThat(alpha).isAtLeast(manualScrimAlpha)
        assertThat(alpha).isAtMost(1f)
        val composited = backdropLuminance * (1f - alpha)
        val contrast = (maxOf(textLuminance, composited) + 0.05f) /
            (minOf(textLuminance, composited) + 0.05f)
        assertThat(contrast).isAtLeast(LegibilityShield.MIN_CONTRAST_RATIO)
    }

    @Test
    fun fullScreenScopeIsCarriedThroughAndRequestsAFullBleedBase() {
        val full = stack(SolidBackdropLayer(alpha = 0.5f), scope = BackdropScope.FULL_SCREEN)
            .renderPlan(EffectsQuality.HIGH, 34)
        val nowPlaying = stack(SolidBackdropLayer(alpha = 0.5f))
            .renderPlan(EffectsQuality.HIGH, 34)

        assertThat(full.scope).isEqualTo(BackdropScope.FULL_SCREEN)
        assertThat(full.fullBleed).isTrue()
        assertThat(nowPlaying.scope).isEqualTo(BackdropScope.NOW_PLAYING)
        assertThat(nowPlaying.fullBleed).isFalse()
    }
}
