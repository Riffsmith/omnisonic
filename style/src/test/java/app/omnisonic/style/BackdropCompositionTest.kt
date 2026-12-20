package app.omnisonic.style

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * T8E1-003: every blur filters the complete accumulated prefix. A second blur's
 * children must contain the first blur node (and therefore the paints before
 * it), not only the segment between the two blurs.
 */
class BackdropCompositionTest {

    private val solidA = BackdropPaint(SolidBackdropLayer(), BackdropPaintSource.SOLID)
    private val solidB = BackdropPaint(SolidBackdropLayer(), BackdropPaintSource.SOLID)
    private val solidC = BackdropPaint(SolidBackdropLayer(), BackdropPaintSource.SOLID)
    private val blur1 = BackdropPaint(
        BlurBackdropLayer(radiusDp = 8.dp, alpha = 0.25f),
        BackdropPaintSource.BLUR_OVER_PRECEDING,
        blursPrecedingLayers = 1,
    )
    private val blur2 = BackdropPaint(
        BlurBackdropLayer(radiusDp = 16.dp, alpha = 0.5f),
        BackdropPaintSource.BLUR_OVER_PRECEDING,
        blursPrecedingLayers = 3,
    )

    @Test
    fun secondBlurWrapsTheFirstBlurGroupAndItsPaints() {
        val nodes = listOf(solidA, blur1, solidB, blur2, solidC).backdropComposition()

        // The second blur replaces the whole prefix at this level, so the
        // prefix is painted once per pass, not once at the parent level too.
        assertThat(nodes).hasSize(2)
        assertThat(nodes[1]).isEqualTo(BackdropPaintNode(solidC))

        val second = nodes[0] as BackdropBlurNode
        assertThat(second.layer).isEqualTo(blur2.layer)
        // The whole prefix, including blur group 1 — this is the defect: the old
        // recursion blurred only B and dropped A from the second filter's input.
        assertThat(second.children).hasSize(2)

        val first = second.children[0] as BackdropBlurNode
        assertThat(first.layer).isEqualTo(blur1.layer)
        assertThat(first.children).containsExactly(BackdropPaintNode(solidA))
        assertThat(second.children[1]).isEqualTo(BackdropPaintNode(solidB))
    }

    @Test
    fun theBlurPrefixIsNotAlsoPaintedAtTheParentLevel() {
        val nodes = listOf(solidA, blur1, solidB, blur2, solidC).backdropComposition()

        // Only the final paint is a top-level leaf; A and B exist solely inside
        // the blur nodes, so a translucent prefix cannot be composited twice.
        assertThat(nodes.filterIsInstance<BackdropPaintNode>().map { it.paint })
            .containsExactly(solidC)
    }

    @Test
    fun everyBlurDescendantListStartsAtTheFirstPaint() {
        val nodes = listOf(solidA, blur1, solidB, blur2, solidC).backdropComposition()
        val second = nodes[0] as BackdropBlurNode

        fun originPaints(node: BackdropNode): List<BackdropPaint> = when (node) {
            is BackdropPaintNode -> listOf(node.paint)
            is BackdropBlurNode -> node.children.flatMap(::originPaints)
        }

        assertThat(second.children.flatMap(::originPaints)).contains(solidA)
    }

    @Test
    fun aBlurWithNothingBeforeItIsNotABlurNode() {
        val nodes = listOf(blur1, solidA).backdropComposition()

        assertThat(nodes).containsExactly(BackdropPaintNode(solidA))
    }
}
