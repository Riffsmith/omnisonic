package app.omnisonic.style

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pixel-level backdrop drawing shared by [BackdropSurface] and the rendering
 * tests (D-101). The surface owns composition and the blur render effect; these
 * functions paint one [BackdropPaint], the optional full-bleed base and the
 * legibility scrim, so every paint in a [BackdropRenderPlan] has an execution
 * path.
 */
fun DrawScope.drawBackdropBase(plan: BackdropRenderPlan, colors: ColorTokens) {
    if (plan.fullBleed) {
        drawRect(colors.background)
    }
}

fun DrawScope.drawBackdropScrim(plan: BackdropRenderPlan, colors: ColorTokens) {
    if (plan.legibilityScrimAlpha > 0f) {
        drawRect(colors.scrim.copy(alpha = plan.legibilityScrimAlpha))
    }
}

fun DrawScope.drawBackdropPaint(
    paint: BackdropPaint,
    colors: ColorTokens,
    artColor: Color?,
    artBitmap: ImageBitmap?,
) {
    val layer = paint.layer
    val blend = layer.blend.toBlendMode()
    when (paint.source) {
        BackdropPaintSource.SOLID -> {
            val solid = layer as SolidBackdropLayer
            drawRect(solid.paintColor(colors), blendMode = blend)
        }

        BackdropPaintSource.GRADIENT -> {
            val gradient = layer as GradientBackdropLayer
            drawRect(
                brush = gradient.brush(colors, artColor, size.height, size.width),
                blendMode = blend,
            )
        }

        BackdropPaintSource.ART_BITMAP -> {
            val art = layer as AlbumArtBackdropLayer
            if (artBitmap != null) {
                val width = size.width * art.scale
                val height = size.height * art.scale
                drawImage(
                    image = artBitmap,
                    dstOffset = IntOffset(
                        ((size.width - width) / 2f).roundToInt(),
                        ((size.height - height) / 2f).roundToInt(),
                    ),
                    dstSize = IntSize(
                        max(1, width.roundToInt()),
                        max(1, height.roundToInt()),
                    ),
                    alpha = art.alpha,
                    blendMode = blend,
                )
            }
        }

        BackdropPaintSource.ART_COLOUR -> {
            val art = layer as AlbumArtBackdropLayer
            val tint = artColor ?: return
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(tint.copy(alpha = art.alpha), tint.copy(alpha = 0f)),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = max(size.width, size.height) * art.scale,
                ),
                blendMode = blend,
            )
        }

        BackdropPaintSource.ART_PLACEHOLDER -> {
            val art = layer as AlbumArtBackdropLayer
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(
                        colors.surfaceContainerHigh.copy(alpha = art.alpha),
                        colors.background.copy(alpha = art.alpha),
                    ),
                    startY = 0f,
                    endY = size.height,
                ),
                blendMode = blend,
            )
        }

        BackdropPaintSource.GRAIN -> {
            val grain = layer as GrainBackdropLayer
            drawGrain(grain, colors, blend)
        }

        BackdropPaintSource.VIGNETTE -> {
            val vignette = layer as VignetteBackdropLayer
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = vignette.strength * vignette.alpha),
                    ),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = max(size.width, size.height) * 0.75f,
                ),
                blendMode = blend,
            )
        }

        BackdropPaintSource.GRADIENT_MESH -> {
            val mesh = layer as GradientMeshBackdropLayer
            val primary = colors.primary.copy(alpha = 0.35f * mesh.intensity * mesh.alpha)
            val container = colors.surfaceContainerHigh.copy(alpha = 0.45f * mesh.intensity * mesh.alpha)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(primary, Color.Transparent),
                    center = Offset(size.width * 0.2f, size.height * 0.25f),
                    radius = max(size.width, size.height) * 0.8f,
                ),
                blendMode = blend,
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(container, Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.7f),
                    radius = max(size.width, size.height) * 0.9f,
                ),
                blendMode = blend,
            )
        }

        // Composed as a render effect over the preceding paints (BackdropSurface).
        BackdropPaintSource.BLUR_OVER_PRECEDING -> Unit
    }
}

/**
 * Deterministic fixed-seed grain over the **complete** surface (T8E1-008,
 * T8R-E4).
 *
 * The cell grid is the real pixel grid at [GRAIN_CELL_PX]. Every sample picks a
 * uniformly distributed cell from the whole grid and accepts it with
 * probability [GrainBackdropLayer.density], so coverage is monotone in density
 * without a threshold that saturates, and the sampled sequence never locks to a
 * column residue (the old `index % columns` walk sampled only every
 * [grainStride]-th column when the width was a multiple of the stride).
 * [grainStride] only caps the number of samples, so a 1080×2400 surface takes
 * 18,000 draws instead of painting the whole grid.
 */
private fun DrawScope.drawGrain(grain: GrainBackdropLayer, colors: ColorTokens, blend: BlendMode) {
    val cell = GRAIN_CELL_PX
    val columns = (size.width / cell).toInt().coerceAtLeast(1)
    val rows = (size.height / cell).toInt().coerceAtLeast(1)
    val cells = columns * rows
    val stride = grainStride(cells)
    val samples = ((cells.toLong() + stride - 1) / stride).toInt()
    var state = GRAIN_SEED
    val color = colors.onBackground.copy(alpha = 0.06f * grain.alpha)
    val dot = Size(cell / 2f, cell / 2f)
    repeat(samples) {
        state = state * GRAIN_MULTIPLIER + GRAIN_INCREMENT
        val picked = (state ushr 33).toInt() % cells
        state = state * GRAIN_MULTIPLIER + GRAIN_INCREMENT
        val value = ((state ushr 33).toInt() and 0xFF) / 255f
        if (value < grain.density) {
            drawRect(
                color = color,
                topLeft = Offset((picked % columns) * cell, (picked / columns) * cell),
                size = dot,
                blendMode = blend,
            )
        }
    }
}

/**
 * Sample-budget divisor: a full-surface grain pass takes
 * `ceil(cells / grainStride(cells))` samples, at most [MAX_GRAIN_CELLS].
 */
internal fun grainStride(cells: Int): Int =
    ((cells.toLong() + MAX_GRAIN_CELLS - 1) / MAX_GRAIN_CELLS).toInt().coerceAtLeast(1)

private fun SolidBackdropLayer.paintColor(colors: ColorTokens): Color {
    val base = colorRole.resolve(colors)
    return base.copy(alpha = base.alpha * alpha)
}

private fun GradientBackdropLayer.brush(
    colors: ColorTokens,
    artColor: Color?,
    height: Float,
    width: Float,
): Brush {
    val start = startColorRole.resolve(colors).tinted(artColor, artTint)
    val end = endColorRole.resolve(colors).tinted(artColor, artTint)
    val stops = listOf(start.copy(alpha = alpha), end.copy(alpha = alpha))
    return when (anchor) {
        BackdropGradientAnchor.TOP -> Brush.verticalGradient(stops, startY = 0f, endY = height)
        BackdropGradientAnchor.BOTTOM -> Brush.verticalGradient(stops.reversed(), startY = 0f, endY = height)
        BackdropGradientAnchor.TOP_AND_BOTTOM ->
            Brush.verticalGradient(listOf(stops[0], stops[1], stops[0]), startY = 0f, endY = height)
        BackdropGradientAnchor.START -> Brush.horizontalGradient(stops, startX = 0f, endX = width)
        BackdropGradientAnchor.END -> Brush.horizontalGradient(stops.reversed(), startX = 0f, endX = width)
        BackdropGradientAnchor.START_AND_END ->
            Brush.horizontalGradient(listOf(stops[0], stops[1], stops[0]), startX = 0f, endX = width)
    }
}

private fun Color.tinted(artColor: Color?, strength: Float): Color =
    if (artColor == null || strength <= 0f) this else androidx.compose.ui.graphics.lerp(this, artColor, strength.coerceIn(0f, 1f))

internal fun BackdropBlend.toBlendMode(): BlendMode = when (this) {
    BackdropBlend.NORMAL -> BlendMode.SrcOver
    BackdropBlend.MULTIPLY -> BlendMode.Multiply
    BackdropBlend.SCREEN -> BlendMode.Screen
    BackdropBlend.OVERLAY -> BlendMode.Overlay
}

private const val GRAIN_CELL_PX = 4f
private const val MAX_GRAIN_CELLS = 20_000
private const val GRAIN_SEED = 0x2545F491L
private const val GRAIN_MULTIPLIER = 6364136223846793005L
private const val GRAIN_INCREMENT = 1442695040888963407L
