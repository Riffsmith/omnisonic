package app.omnisonic.style

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

/**
 * T8R-E1: a blur expands to a sharp and a blurred pass over the complete
 * accumulated prefix, so nesting one blur inside the next multiplies the
 * emitted paint leaves: 2^(N+1)-2 for N blurs. An imported document has no
 * layer/blur count bound, so the plan must impose one and report it instead of
 * letting Compose execute an exponential tree.
 *
 * The measured value is the number of [BackdropPaintNode] leaves the emitted
 * tree expands to, i.e. how many times each paint's draw call would run.
 */
class BackdropBlurExpansionTest {

    private fun blur(at: Int) = BackdropPaint(
        BlurBackdropLayer(radiusDp = (at + 1).dp, alpha = 0.5f),
        BackdropPaintSource.BLUR_OVER_PRECEDING,
        blursPrecedingLayers = at,
    )

    /** One opaque base paint, then [blurs] blurs, each over the accumulated prefix. */
    private fun plan(blurs: Int) = BackdropStack(
        layers = buildList {
            add(SolidBackdropLayer())
            repeat(blurs) { add(BlurBackdropLayer(radiusDp = (it + 1).dp, alpha = 0.5f)) }
        },
    ).renderPlan(EffectsQuality.HIGH, apiLevel = 34)

    private fun expandedLeaves(nodes: List<BackdropNode>): Int = nodes.sumOf { node ->
        when (node) {
            is BackdropPaintNode -> 1
            is BackdropBlurNode -> node.passes().sumOf { expandedLeaves(it.children) }
        }
    }

    private fun measuredLeaves(blurs: Int): Int = expandedLeaves(plan(blurs).paints.backdropComposition())

    @Test
    fun theEmittedPaintLeafCountIsBoundedInsteadOfDoublingPerBlur() {
        // Unbounded, this sequence doubles per blur: 2, 4, 8, 16, 64 at six and
        // 1,024 at ten — the audit's "paint A 1,024 times" reproduction. The bound
        // keeps the deepest ordinary stack at 2^MAX_RETAINED_BLURS leaves.
        val uncapped = listOf(1, 2, 3, 4).map(::measuredLeaves)
        assertThat(uncapped).containsExactly(2, 4, 8, 16).inOrder()

        val atSix = measuredLeaves(6)
        val atTen = measuredLeaves(10)
        assertThat(atSix).isAtMost(16)
        assertThat(atTen).isAtMost(16)
        assertThat(atTen).isEqualTo(atSix)
    }

    @Test
    fun blursBeyondTheBoundAreReportedInsteadOfSilentlyDropped() {
        val plan = plan(10)
        val reportedBlurs = plan.unsupported.filterIsInstance<BlurBackdropLayer>()

        assertThat(reportedBlurs).hasSize(10 - MAX_RETAINED_BLURS)
        // The retained prefix is still a valid tree: every blur has content.
        assertThat(plan.paints.count { it.source == BackdropPaintSource.BLUR_OVER_PRECEDING })
            .isEqualTo(MAX_RETAINED_BLURS)
    }

    @Test
    fun anOrdinaryStackKeepsItsPaintedOrderAndPrefixContainment() {
        val nodes = listOf(
            BackdropPaint(SolidBackdropLayer(), BackdropPaintSource.SOLID),
            blur(at = 1),
            BackdropPaint(SolidBackdropLayer(alpha = 0.4f), BackdropPaintSource.SOLID),
            blur(at = 3),
            BackdropPaint(SolidBackdropLayer(colorRole = BackdropColorRole.PRIMARY), BackdropPaintSource.SOLID),
        ).backdropComposition()

        // The second blur wraps the first, and the trailing paint stays on top.
        assertThat(nodes).hasSize(2)
        assertThat(nodes[1]).isInstanceOf(BackdropPaintNode::class.java)
        val second = nodes[0] as BackdropBlurNode
        assertThat(second.children.first()).isInstanceOf(BackdropBlurNode::class.java)
        // blur1 over one paint = 2 leaves, blur2 over (blur1 + B) = 6, plus C.
        assertWithMessage("two blurs and a trailing paint expand to seven leaves")
            .that(expandedLeaves(nodes))
            .isEqualTo(7)
    }
}
