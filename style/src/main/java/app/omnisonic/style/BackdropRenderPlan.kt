package app.omnisonic.style

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * How a backdrop layer is actually painted (D-101). Every value except
 * [BLUR_OVER_PRECEDING] draws pixels itself; the blur value is composed by the
 * surface as a render effect over the paints before it, so it never advertises
 * a layer the renderer cannot show.
 */
enum class BackdropPaintSource {
    SOLID,
    GRADIENT,
    ART_BITMAP,
    ART_COLOUR,
    ART_PLACEHOLDER,
    BLUR_OVER_PRECEDING,
    GRAIN,
    VIGNETTE,
    GRADIENT_MESH,
}

@Immutable
data class BackdropPaint(
    val layer: BackdropLayer,
    val source: BackdropPaintSource,
    /** Number of paints a [BackdropPaintSource.BLUR_OVER_PRECEDING] entry filters. */
    val blursPrecedingLayers: Int = 0,
)

/**
 * What the backdrop renderer will paint for one resolved stack. [unsupported]
 * keeps the layers [BackdropStack.effectiveLayers] drops (API floor, quality
 * tier), a leading blur with nothing to filter, and a retained blur the surface
 * cannot honour (T8E1-007): a `blend` other than `NORMAL` (Compose can
 * crossfade a blurred copy but cannot composite it with an arbitrary blend
 * mode), or a `NAV_BAR` scope (a surface-local blur cannot isolate the
 * navigation-bar region), and — T8R-E1 — every blur past [MAX_RETAINED_BLURS],
 * because nested blurs multiply the executed paint tree. Those configurations
 * are reported and skipped instead of silently painted or silently capped. A
 * caller can therefore state exactly what is not rendered.
 */
@Immutable
data class BackdropRenderPlan(
    val scope: BackdropScope,
    val paints: List<BackdropPaint>,
    val unsupported: List<BackdropLayer>,
    val legibilityScrimAlpha: Float,
    val fullBleed: Boolean,
)

/**
 * The production consumer's plan (`BackdropSurface`, TODO 6c): derives the
 * shield's two luminances from the resolved tokens exactly as the screen will
 * paint them.
 *
 * T8E1-004: the backdrop side is the *conservative upper bound* of the painted
 * result — the brightest pixel of the cover sample ([artLuminanceBound]) or the
 * extracted tint/container when no sample is available, raised by every later
 * layer that can lighten it — rather than one dominant colour that a large
 * bright region can contradict. The text side is the dimmest text role the
 * player actually paints (`onSurface`, `onSurfaceVariant`); `onBackground` is
 * not the player's text colour. Where a text role's luminance makes 4.5:1
 * unreachable at any scrim, [LegibilityShield] keeps the manual floor and the
 * documented claim is narrowed rather than overclaimed.
 */
fun BackdropStack.renderPlan(
    colors: ColorTokens,
    effects: EffectTokens,
    apiLevel: Int,
    artColor: Color? = null,
    hasArtBitmap: Boolean = false,
    artLuminanceBound: Float? = null,
): BackdropRenderPlan = renderPlan(
    quality = effects.effectsQuality,
    apiLevel = apiLevel,
    artColor = artColor,
    hasArtBitmap = hasArtBitmap,
    backdropLuminance = paintedUpperBound(
        colors = colors,
        quality = effects.effectsQuality,
        apiLevel = apiLevel,
        artColor = artColor,
        hasArtBitmap = hasArtBitmap,
        artLuminanceBound = artLuminanceBound,
    ),
    textLuminance = minOf(
        colors.onSurface.luminance(),
        colors.onSurfaceVariant.luminance(),
    ),
    manualScrimAlpha = effects.backdropOverlayAlpha,
    autoShieldEnabled = effects.backdropLegibilityShield,
)

/**
 * Resolves one [BackdropStack] into the exact paint list the surface executes,
 * using the same [BackdropStack.effectiveLayers] degradation as the tokens.
 *
 * The legibility scrim only exists for art-bearing stacks: the manual
 * `backdropOverlayAlpha` becomes the floor for those, while the default
 * art-free stack keeps a zero scrim so its rendered appearance is unchanged.
 * [backdropLuminance] is the caller's measurement of the painted backdrop; the
 * production overload supplies the conservative upper bound.
 */
fun BackdropStack.renderPlan(
    quality: EffectsQuality,
    apiLevel: Int,
    artColor: Color? = null,
    hasArtBitmap: Boolean = false,
    backdropLuminance: Float = 0f,
    textLuminance: Float = 0f,
    manualScrimAlpha: Float = 0f,
    autoShieldEnabled: Boolean = false,
): BackdropRenderPlan {
    val tier = quality.resolveTier()
    val effective = effectiveLayers(quality, apiLevel)
    val unsupported = layers.filterTo(mutableListOf()) { layer ->
        !layer.supportedOn(apiLevel) ||
            (tier == EffectsQuality.LOW && layer.type in BackdropStack.AGSL_ONLY_TYPES)
    }

    val paints = mutableListOf<BackdropPaint>()
    var retainedBlurs = 0
    for (layer in effective) {
        val source = when (layer) {
            is SolidBackdropLayer -> BackdropPaintSource.SOLID
            is GradientBackdropLayer -> BackdropPaintSource.GRADIENT
            is AlbumArtBackdropLayer -> when {
                hasArtBitmap -> BackdropPaintSource.ART_BITMAP
                artColor != null -> BackdropPaintSource.ART_COLOUR
                else -> BackdropPaintSource.ART_PLACEHOLDER
            }
            is BlurBackdropLayer -> BackdropPaintSource.BLUR_OVER_PRECEDING
            is GrainBackdropLayer -> BackdropPaintSource.GRAIN
            is VignetteBackdropLayer -> BackdropPaintSource.VIGNETTE
            is GradientMeshBackdropLayer -> BackdropPaintSource.GRADIENT_MESH
        }
        if (source == BackdropPaintSource.BLUR_OVER_PRECEDING && paints.isEmpty()) {
            unsupported += layer
            continue
        }
        // T8E1-007: a blur the surface cannot honour is reported, not quietly
        // painted as NORMAL/NOW_PLAYING.
        if (layer is BlurBackdropLayer &&
            (layer.blend != BackdropBlend.NORMAL || layer.scope == BackdropBlurScope.NAV_BAR)
        ) {
            unsupported += layer
            continue
        }
        // T8R-E1: each blur doubles the executed paint tree, so past the retained
        // bound the layer is reported rather than expanding Compose execution.
        if (layer is BlurBackdropLayer) {
            if (retainedBlurs >= MAX_RETAINED_BLURS) {
                unsupported += layer
                continue
            }
            retainedBlurs += 1
        }
        paints += BackdropPaint(
            layer = layer,
            source = source,
            blursPrecedingLayers = if (source == BackdropPaintSource.BLUR_OVER_PRECEDING) paints.size else 0,
        )
    }

    val hasArt = effective.any { it is AlbumArtBackdropLayer }
    val scrimAlpha = if (hasArt) {
        LegibilityShield.scrimAlpha(
            backdropLuminance = backdropLuminance.coerceIn(0f, 1f),
            textLuminance = textLuminance,
            manualScrimAlpha = manualScrimAlpha,
            autoShieldEnabled = autoShieldEnabled,
        )
    } else {
        0f
    }

    return BackdropRenderPlan(
        scope = scope,
        paints = paints,
        unsupported = unsupported,
        legibilityScrimAlpha = scrimAlpha,
        fullBleed = scope == BackdropScope.FULL_SCREEN,
    )
}

/**
 * The brightest luminance any retained layer can put on screen (T8E1-004,
 * T8R-E2).
 *
 * Layers paint in order with `SrcOver`, so a partially transparent source `S`
 * at alpha `a` over the running result `B` composites to `(1-a)B + aS` — which
 * is above `max(B, aS)`. The bound therefore walks the retained paints in paint
 * order and carries `bound = max(bound, (1-a)bound + aS)` for every layer with
 * a translucent source: solids and gradients at their alpha, the art layer at
 * its alpha (brightest sample, then extracted tint, then the placeholder's
 * `surfaceContainerHigh` stop), grain's 6%, and the gradient mesh's two
 * sequential radial sources at `0.35 × intensity × alpha` and
 * `0.45 × intensity × alpha`. `SCREEN`/`OVERLAY` are not bounded by their
 * inputs, so a retained layer using either is unbounded (1.0) — an honest
 * over-estimate that can only raise the scrim. A blur does not change colour and
 * a vignette only darkens, so they leave the bound unchanged.
 */
private fun BackdropStack.paintedUpperBound(
    colors: ColorTokens,
    quality: EffectsQuality,
    apiLevel: Int,
    artColor: Color?,
    hasArtBitmap: Boolean,
    artLuminanceBound: Float?,
): Float {
    val effective = effectiveLayers(quality, apiLevel)
    var bound = 0f
    var retainedBlurs = 0
    var hasPaint = false
    for (layer in effective) {
        // A blur never paints colour itself; the reported/capped ones do not
        // paint at all, so skipping them mirrors the retained paint list.
        if (layer is BlurBackdropLayer) {
            if (!hasPaint) continue
            if (layer.blend != BackdropBlend.NORMAL || layer.scope == BackdropBlurScope.NAV_BAR) continue
            if (retainedBlurs >= MAX_RETAINED_BLURS) continue
            retainedBlurs += 1
            continue
        }
        if (layer.blend == BackdropBlend.SCREEN || layer.blend == BackdropBlend.OVERLAY) return 1f
        bound = when (layer) {
            is SolidBackdropLayer -> {
                val solid = layer.colorRole.resolve(colors)
                bound.over(solid.luminance(), solid.alpha * layer.alpha)
            }
            is GradientBackdropLayer -> {
                val start = layer.startColorRole.resolve(colors).tintedForBound(artColor, layer.artTint)
                val end = layer.endColorRole.resolve(colors).tintedForBound(artColor, layer.artTint)
                bound.over(maxOf(start.luminance(), end.luminance()), layer.alpha)
            }
            is AlbumArtBackdropLayer -> {
                val source = when {
                    hasArtBitmap -> artLuminanceBound
                        ?: artColor?.luminance()
                        ?: colors.surfaceContainerHigh.luminance()
                    artColor != null -> artColor.luminance()
                    else -> colors.surfaceContainerHigh.luminance()
                }
                bound.over(source, layer.alpha)
            }
            is GrainBackdropLayer -> bound.over(colors.onBackground.luminance(), 0.06f * layer.alpha)
            is VignetteBackdropLayer -> bound
            is GradientMeshBackdropLayer -> {
                val primary = bound.over(colors.primary.luminance(), 0.35f * layer.intensity * layer.alpha)
                primary.over(
                    colors.surfaceContainerHigh.luminance(),
                    0.45f * layer.intensity * layer.alpha,
                )
            }
            is BlurBackdropLayer -> bound
        }
        hasPaint = true
    }
    return bound
}

/** `SrcOver` of [source] at [alpha] over this backdrop luminance, never below it. */
private fun Float.over(source: Float, alpha: Float): Float {
    val composited = (1f - alpha.coerceIn(0f, 1f)) * this + alpha.coerceIn(0f, 1f) * source
    return maxOf(this, composited)
}

private fun Color.tintedForBound(artColor: Color?, strength: Float): Color =
    if (artColor == null || strength <= 0f) this else lerp(this, artColor, strength.coerceIn(0f, 1f))
