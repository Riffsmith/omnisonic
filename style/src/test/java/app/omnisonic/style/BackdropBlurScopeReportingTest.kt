package app.omnisonic.style

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * T8E1-007: a retained blur parameter must either paint or be reported.
 * `FULL_SCREEN` samples beyond the surface bounds while `NOW_PLAYING` clamps;
 * `NAV_BAR` and non-`NORMAL` blends cannot be honoured by a surface-local blur,
 * so they are reported in `unsupported` and not painted.
 */
class BackdropBlurScopeReportingTest {

    @Test
    fun everyScopeHasADeclaredSamplingExtent() {
        assertThat(BackdropBlurScope.NOW_PLAYING.samplesBeyondBounds).isFalse()
        assertThat(BackdropBlurScope.NAV_BAR.samplesBeyondBounds).isFalse()
        assertThat(BackdropBlurScope.FULL_SCREEN.samplesBeyondBounds).isTrue()
    }

    @Test
    fun aNormalBlendBlurIsPainted() {
        val plan = stack(BackdropBlend.NORMAL).renderPlan(EffectsQuality.HIGH, apiLevel = 34)

        assertThat(plan.unsupported).isEmpty()
        assertThat(plan.paints.map { it.source })
            .containsExactly(BackdropPaintSource.SOLID, BackdropPaintSource.BLUR_OVER_PRECEDING)
            .inOrder()
    }

    @Test
    fun anUnsupportedBlurBlendIsReportedInsteadOfPaintedAsNormal() {
        for (blend in listOf(BackdropBlend.MULTIPLY, BackdropBlend.SCREEN, BackdropBlend.OVERLAY)) {
            val blur = BlurBackdropLayer(radiusDp = 12.dp, blend = blend)
            val plan = stack(blend).renderPlan(EffectsQuality.HIGH, apiLevel = 34)

            assertThat(plan.unsupported).contains(blur)
            assertThat(plan.paints.map { it.source })
                .doesNotContain(BackdropPaintSource.BLUR_OVER_PRECEDING)
        }
    }

    @Test
    fun aNavBarScopedBlurIsReportedInsteadOfSilentlyClamped() {
        val blur = BlurBackdropLayer(radiusDp = 12.dp, scope = BackdropBlurScope.NAV_BAR)
        val plan = BackdropStack(layers = listOf(SolidBackdropLayer(), blur))
            .renderPlan(EffectsQuality.HIGH, apiLevel = 34)

        assertThat(plan.unsupported).contains(blur)
        assertThat(plan.paints.map { it.source })
            .doesNotContain(BackdropPaintSource.BLUR_OVER_PRECEDING)
    }

    @Test
    fun aLeadingBlurIsStillReported() {
        val blur = BlurBackdropLayer(radiusDp = 12.dp)
        val plan = BackdropStack(layers = listOf(blur, SolidBackdropLayer()))
            .renderPlan(EffectsQuality.HIGH, apiLevel = 34)

        assertThat(plan.unsupported).contains(blur)
        assertThat(plan.paints.map { it.source }).containsExactly(BackdropPaintSource.SOLID)
    }

    private fun stack(blend: BackdropBlend) = BackdropStack(
        layers = listOf(
            SolidBackdropLayer(),
            BlurBackdropLayer(radiusDp = 12.dp, blend = blend),
        ),
    )
}
