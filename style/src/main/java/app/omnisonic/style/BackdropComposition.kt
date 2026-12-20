package app.omnisonic.style

import androidx.compose.runtime.Immutable

/**
 * The ordered node tree [BackdropSurface] executes for one plan (T8E1-002/003).
 *
 * A paint is one leaf. A blur is a node whose children are *the complete
 * accumulated result of every layer before it* — including earlier blur nodes —
 * so a second blur filters the first blur's output instead of only the segment
 * between the two. The surface keeps the sharp child group and composites a
 * blurred copy of the same children over it at the layer's alpha, which makes
 * alpha a crossfade rather than an attenuation of the only copy.
 */
@Immutable
sealed interface BackdropNode

/** One painted layer; [paint] is the plan entry the renderer executes. */
@Immutable
data class BackdropPaintNode(val paint: BackdropPaint) : BackdropNode

/** A blur over [children]; the surface draws them sharp and blurred at [layer]'s alpha. */
@Immutable
data class BackdropBlurNode(
    val layer: BlurBackdropLayer,
    val children: List<BackdropNode>,
) : BackdropNode

/**
 * One composited copy of a blur node's children (T8E1-002). The surface emits
 * every pass in order: the sharp copy at [alpha] 1 first, then the blurred copy
 * at the blur layer's own alpha. That is what makes the blur alpha a crossfade
 * instead of an attenuation of the only surviving copy — alpha 0 keeps the
 * sharp backdrop, alpha 1 is the fully blurred result.
 */
@Immutable
data class BackdropPass(
    val children: List<BackdropNode>,
    val alpha: Float,
    val blur: BlurBackdropLayer?,
)

/** The passes a blur node expands to, in draw order. */
fun BackdropBlurNode.passes(): List<BackdropPass> = listOf(
    BackdropPass(children = children, alpha = 1f, blur = null),
    BackdropPass(children = children, alpha = layer.alpha, blur = layer),
)

/**
 * Builds the node tree by accumulating a prefix: each blur node captures the
 * whole prefix built so far and *replaces* it at this level, so the prefix is
 * painted exactly once per pass (sharp, then blurred) instead of also being
 * painted at the parent level — the latter would double-composite translucent
 * layers. Later paints append after the blur node. Iterative on purpose — the
 * previous recursive shape could not express a blur over a blur.
 */
fun List<BackdropPaint>.backdropComposition(): List<BackdropNode> {
    val nodes = mutableListOf<BackdropNode>()
    for (paint in this) {
        if (paint.source == BackdropPaintSource.BLUR_OVER_PRECEDING) {
            val layer = paint.layer as BlurBackdropLayer
            // A blur with nothing before it blurs nothing; the plan already
            // moves that case to `unsupported`, this only keeps the tree valid.
            if (nodes.isEmpty()) continue
            val prefix = nodes.toList()
            nodes.clear()
            nodes += BackdropBlurNode(layer = layer, children = prefix)
        } else {
            nodes += BackdropPaintNode(paint)
        }
    }
    return nodes
}
