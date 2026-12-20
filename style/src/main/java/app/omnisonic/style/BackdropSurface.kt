package app.omnisonic.style

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Paints a [BackdropStack] behind its content (D-13, D-101). Renderers consume
 * exactly [BackdropStack.effectiveLayers] through [renderPlan], so the API/tier
 * drop rules live in the tokens and every layer the plan keeps has a paint
 * path: solid, gradient, album art (bitmap, extracted colour or documented
 * placeholder), blur over the paints before it, grain, vignette and gradient
 * mesh. Layers the device or tier cannot run are reported by
 * [BackdropRenderPlan.unsupported].
 *
 * [artColor] is the extracted cover colour; [artBitmap] is the cover sample the
 * art layer draws; [artLuminanceBound] is the brightest luminance in that sample
 * (T8E1-004), which the shield uses instead of the dominant tint so a bright
 * region behind text cannot be measured away. Supplying neither colour nor
 * bitmap keeps the documented placeholder treatment so the art layer is never
 * an empty container. The legibility scrim is applied only to art-bearing
 * stacks, which keeps an art-free default stack unchanged.
 */
@Composable
fun BackdropSurface(
    modifier: Modifier = Modifier,
    stack: BackdropStack = OmnisonicTheme.tokens.effects.backdropStack,
    artColor: Color? = null,
    artBitmap: ImageBitmap? = null,
    artLuminanceBound: Float? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val tokens = OmnisonicTheme.tokens
    val effects = tokens.effects
    val apiLevel = Build.VERSION.SDK_INT
    // T8E1-006: the plan reads `tokens.colors`, so a colour-role change must
    // recompute the scrim even when stack/effects/art are equal.
    val plan = remember(stack, effects, tokens.colors, apiLevel, artColor, artBitmap, artLuminanceBound) {
        stack.renderPlan(
            colors = tokens.colors,
            effects = effects,
            apiLevel = apiLevel,
            artColor = artColor,
            hasArtBitmap = artBitmap != null,
            artLuminanceBound = artLuminanceBound,
        )
    }
    val composition = remember(plan.paints) { plan.paints.backdropComposition() }
    Box(modifier) {
        Box(
            Modifier
                .matchParentSize()
                .drawBehind { drawBackdropBase(plan, tokens.colors) },
        )
        BackdropNodes(composition, tokens.colors, artColor, artBitmap)
        Box(
            Modifier
                .matchParentSize()
                .drawBehind { drawBackdropScrim(plan, tokens.colors) },
        )
        content()
    }
}

/**
 * Emits the composition tree in order (T8E1-002/003). A blur node keeps the
 * sharp accumulated prefix and composites a blurred copy of the *same* prefix
 * over it at the layer's alpha, so alpha 0 leaves the sharp backdrop unchanged
 * and alpha 1 is the fully blurred result. The second blur's prefix therefore
 * contains the first blur node, not only the segment after it.
 */
@Composable
private fun BoxScope.BackdropNodes(
    nodes: List<BackdropNode>,
    colors: ColorTokens,
    artColor: Color?,
    artBitmap: ImageBitmap?,
) {
    nodes.forEach { node ->
        when (node) {
            is BackdropPaintNode -> Box(
                Modifier
                    .matchParentSize()
                    .drawBehind { drawBackdropPaint(node.paint, colors, artColor, artBitmap) },
            )

            is BackdropBlurNode -> node.passes().forEach { pass ->
                val blur = pass.blur
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = pass.alpha }
                        .then(
                            if (blur == null) {
                                Modifier
                            } else {
                                Modifier.blur(
                                    blur.radiusDp,
                                    edgeTreatment = if (blur.scope.samplesBeyondBounds) {
                                        BlurredEdgeTreatment.Unbounded
                                    } else {
                                        BlurredEdgeTreatment.Rectangle
                                    },
                                )
                            },
                        ),
                ) {
                    BackdropNodes(pass.children, colors, artColor, artBitmap)
                }
            }
        }
    }
}
