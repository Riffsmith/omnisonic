package app.omnisonic.style

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.jupiter.api.Test

/**
 * T8E1-002: the surface's blur composition keeps the sharp accumulated prefix
 * and composites a blurred copy over it at the blur layer's alpha.
 *
 * This is the composition contract the renderer executes. Robolectric's
 * software canvas ignores `graphicsLayer` alpha once a blur modifier is present
 * and never applies `RenderEffect`, so the *appearance* of the crossfade is
 * `[UNKNOWN device]`; the pass list is the JVM-provable part.
 */
class BackdropBlurPassTest {

    private val paint = BackdropPaint(SolidBackdropLayer(), BackdropPaintSource.SOLID)

    private fun blurNode(alpha: Float) = BackdropBlurNode(
        layer = BlurBackdropLayer(radiusDp = 12.dp, alpha = alpha),
        children = listOf(BackdropPaintNode(paint)),
    )

    @Test
    fun aBlurAlwaysEmitsASharpPassBeforeItsBlurredPass() {
        val passes = blurNode(alpha = 0.6f).passes()

        assertThat(passes).hasSize(2)
        assertThat(passes[0].alpha).isEqualTo(1f)
        assertThat(passes[0].blur).isNull()
        assertThat(passes[0].children).containsExactly(BackdropPaintNode(paint))
        assertThat(passes[1].alpha).isEqualTo(0.6f)
        assertThat(passes[1].blur?.alpha).isEqualTo(0.6f)
        assertThat(passes[1].children).containsExactly(BackdropPaintNode(paint))
    }

    @Test
    fun alphaZeroStillPaintsTheSharpPrefix() {
        val passes = blurNode(alpha = 0f).passes()

        assertThat(passes).hasSize(2)
        assertThat(passes[0].alpha).isEqualTo(1f)
        assertThat(passes[0].blur).isNull()
        assertThat(passes[1].alpha).isEqualTo(0f)
    }

    @Test
    fun theBlurAlphaNeverAppliesToTheSharpCopy() {
        for (alpha in listOf(0f, 0.25f, 0.6f, 1f)) {
            val sharp = blurNode(alpha).passes().first { it.blur == null }
            assertThat(sharp.alpha).isEqualTo(1f)
        }
    }

    /**
     * The passes are only the contract if the surface executes them: it must
     * compose every blur node through [passes] with that pass's alpha and blur,
     * not lay a single attenuated copy down itself. A source guard, because
     * Robolectric applies neither `RenderEffect` nor a `graphicsLayer` alpha on a
     * blurred layer, so no captured pixel can distinguish the two shapes here.
     */
    @Test
    fun theSurfaceComposesBlurNodesThroughTheirPasses() {
        val source = File(styleDir, "BackdropSurface.kt").readText()

        assertThat(source).contains("node.passes().forEach { pass ->")
        assertThat(source).contains("graphicsLayer { alpha = pass.alpha }")
        assertThat(source).doesNotContain("alpha = node.layer.alpha")
    }

    private companion object {
        val styleDir = File("src/main/java/app/omnisonic/style")
    }
}
