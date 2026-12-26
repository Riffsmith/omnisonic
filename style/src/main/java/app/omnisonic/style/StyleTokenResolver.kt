package app.omnisonic.style

import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.BackdropAnchor
import app.omnisonic.core.model.style.BackdropBlendMode
import app.omnisonic.core.model.style.BackdropBlurExtent
import app.omnisonic.core.model.style.BackdropColor
import app.omnisonic.core.model.style.BackdropExtent
import app.omnisonic.core.model.style.CornerRoundness
import app.omnisonic.core.model.style.ProgressiveBlur
import app.omnisonic.core.model.style.QualityTier
import app.omnisonic.core.model.style.StyleAlbumArtBackdropLayer
import app.omnisonic.core.model.style.StyleBackdrop
import app.omnisonic.core.model.style.StyleBackdropLayer
import app.omnisonic.core.model.style.StyleBlurBackdropLayer
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleGradientBackdropLayer
import app.omnisonic.core.model.style.StyleGradientMeshBackdropLayer
import app.omnisonic.core.model.style.StyleGrainBackdropLayer
import app.omnisonic.core.model.style.StyleSolidBackdropLayer
import app.omnisonic.core.model.style.StyleVignetteBackdropLayer

/**
 * Pure profile → [StyleTokens] resolution (`docs/omnisonic/style/style-profiles.md`
 * §Resolution). The input is always a decoded (hence validated) [StyleDocument]
 * that the loader already merged over its built-in default, so this function has
 * no I/O, no Android context and no fallback path: unknown or out-of-range input
 * cannot exist here.
 *
 * Colour is the one group derived rather than copied: [ColorSchemeDerivation]
 * resolves the document's colour enums over the explicit [ColorEnvironment] the
 * host supplies (TODO 6a, D-88). Every other group the v1 document cannot
 * express yet stays at [DefaultStyleTokens]. The per-list library geometry
 * resolves into [StyleTokens.library] (TODO 7b, D-121) and the resolved
 * now-playing layout (TODO 8a) rides in [StyleTokens.nowPlaying]. There is no
 * global grid pair: every list surface reads its own resolved group.
 */
object StyleTokenResolver {

    fun resolve(
        document: StyleDocument,
        environment: ColorEnvironment = DefaultColorEnvironment,
    ): StyleTokens {
        val base = DefaultStyleTokens
        val app = document.app
        val effects = app.effects
        val pages = document.pages
        val fonts = FontTokens(
            fontFamilies = FontFamilies(
                title = app.fontFamilies.title,
                body = app.fontFamilies.body,
                lyrics = app.fontFamilies.lyrics,
                nav = app.fontFamilies.nav,
            ),
            customFontUris = base.fonts.customFontUris,
        )

        val typography = base.typography.withFamilies(fonts)
        // One derivation, one published scheme: the progress roles a renderer
        // paints must be the same roles carried by `StyleTokens.colors`
        // (TODO 8d T8D-01), so the scheme is computed once and read twice.
        val colors = ColorSchemeDerivation.resolve(app, environment)
        val navigation = resolveNavigationTokens(document.navigation)

        return StyleTokens(
            colors = colors,
            typography = typography,
            spacing = base.spacing,
            shapes = base.shapes.copy(cornerScale = app.cornerScale.toToken()),
            layout = base.layout.copy(
                miniPlayerProgressHeight = document.nowPlaying.compact.progress.heightDp.dp,
                nowPlayingBarHeight = compactBarHeightFor(document.nowPlaying.compact.geometry.size),
                portraitNavigation = navigation.portraitType,
                landscapeNavigation = navigation.landscapeType,
            ),
            library = resolveLibraryLayout(pages),
            imagery = base.imagery,
            surfaces = base.surfaces.copy(
                navBar = base.surfaces.navBar.copy(
                    alpha = (1f - document.navigation.transparency).coerceIn(0f, 1f),
                ),
            ),
            effects = base.effects.copy(
                backdropStack = document.nowPlaying.background?.toStack() ?: base.effects.backdropStack,
                backdropOverlayAlpha = effects.overlayAlpha,
                backdropLegibilityShield = effects.legibilityShield,
                progressiveBlur = effects.progressiveBlur.toToken(),
                effectsQuality = effects.quality.toToken(),
                audioReactive = effects.audioReactive,
                artColorFollowing = effects.artColorFollowing,
                tiltParallaxEnabled = effects.tiltParallax,
                tiltParallaxMaxOffsetDp = effects.tiltParallaxMaxOffsetDp.dp,
            ),
            motion = base.motion,
            fonts = fonts,
            nowPlaying = resolveNowPlayingLayout(
                document.nowPlaying,
                progressTokens = DefaultProgressTokens.copy(
                    trackColor = colors.progressTrack,
                    activeColor = colors.progressActive,
                    labelStyle = typography.caption,
                ),
                colorResolver = { choice -> resolveStyleColorChoice(choice, colors) },
                thumbnailSize = base.imagery.listThumbSize,
            ),
            navigation = navigation,
        )
    }
}

private fun CornerRoundness.toToken(): CornerScale = when (this) {
    CornerRoundness.DEFAULT -> CornerScale.DEFAULT
    CornerRoundness.MEDIUM -> CornerScale.MEDIUM
    CornerRoundness.LARGE -> CornerScale.LARGE
    CornerRoundness.EXTRA_LARGE -> CornerScale.EXTRA_LARGE
}

private fun QualityTier.toToken(): EffectsQuality = when (this) {
    QualityTier.AUTO -> EffectsQuality.AUTO
    QualityTier.LOW -> EffectsQuality.LOW
    QualityTier.HIGH -> EffectsQuality.HIGH
}

private fun ProgressiveBlur.toToken(): ProgressiveBlurMode = when (this) {
    ProgressiveBlur.AUTO -> ProgressiveBlurMode.AUTO
    ProgressiveBlur.ON -> ProgressiveBlurMode.ON
    ProgressiveBlur.OFF -> ProgressiveBlurMode.OFF
}

private fun StyleBackdrop.toStack(): BackdropStack = BackdropStack(
    scope = extent.toToken(),
    layers = layers.map { it.toLayer() },
)

private fun BackdropExtent.toToken(): BackdropScope = when (this) {
    BackdropExtent.NOW_PLAYING -> BackdropScope.NOW_PLAYING
    BackdropExtent.FULL_SCREEN -> BackdropScope.FULL_SCREEN
}

private fun BackdropBlendMode.toToken(): BackdropBlend = when (this) {
    BackdropBlendMode.NORMAL -> BackdropBlend.NORMAL
    BackdropBlendMode.MULTIPLY -> BackdropBlend.MULTIPLY
    BackdropBlendMode.SCREEN -> BackdropBlend.SCREEN
    BackdropBlendMode.OVERLAY -> BackdropBlend.OVERLAY
}

private fun BackdropColor.toToken(): BackdropColorRole = when (this) {
    BackdropColor.BACKGROUND -> BackdropColorRole.BACKGROUND
    BackdropColor.SURFACE -> BackdropColorRole.SURFACE
    BackdropColor.SURFACE_DIM -> BackdropColorRole.SURFACE_DIM
    BackdropColor.SURFACE_CONTAINER_LOW -> BackdropColorRole.SURFACE_CONTAINER_LOW
    BackdropColor.SURFACE_CONTAINER -> BackdropColorRole.SURFACE_CONTAINER
    BackdropColor.SURFACE_CONTAINER_HIGH -> BackdropColorRole.SURFACE_CONTAINER_HIGH
    BackdropColor.SCRIM -> BackdropColorRole.SCRIM
    BackdropColor.PRIMARY -> BackdropColorRole.PRIMARY
}

private fun BackdropAnchor.toToken(): BackdropGradientAnchor = when (this) {
    BackdropAnchor.TOP -> BackdropGradientAnchor.TOP
    BackdropAnchor.BOTTOM -> BackdropGradientAnchor.BOTTOM
    BackdropAnchor.TOP_AND_BOTTOM -> BackdropGradientAnchor.TOP_AND_BOTTOM
    BackdropAnchor.START -> BackdropGradientAnchor.START
    BackdropAnchor.END -> BackdropGradientAnchor.END
    BackdropAnchor.START_AND_END -> BackdropGradientAnchor.START_AND_END
}

private fun BackdropBlurExtent.toToken(): BackdropBlurScope = when (this) {
    BackdropBlurExtent.NOW_PLAYING -> BackdropBlurScope.NOW_PLAYING
    BackdropBlurExtent.NAV_BAR -> BackdropBlurScope.NAV_BAR
    BackdropBlurExtent.FULL_SCREEN -> BackdropBlurScope.FULL_SCREEN
}

private fun StyleBackdropLayer.toLayer(): BackdropLayer = when (this) {
    is StyleSolidBackdropLayer -> SolidBackdropLayer(
        colorRole = color.toToken(),
        alpha = alpha,
        blend = blend.toToken(),
    )

    is StyleGradientBackdropLayer -> GradientBackdropLayer(
        anchor = anchor.toToken(),
        startColorRole = startColor.toToken(),
        endColorRole = endColor.toToken(),
        artTint = artTint,
        alpha = alpha,
        blend = blend.toToken(),
    )

    is StyleAlbumArtBackdropLayer -> AlbumArtBackdropLayer(
        scale = scale,
        alpha = alpha,
        blend = blend.toToken(),
    )

    is StyleBlurBackdropLayer -> BlurBackdropLayer(
        radiusDp = radiusDp.dp,
        scope = extent.toToken(),
        alpha = alpha,
        blend = blend.toToken(),
    )

    is StyleGrainBackdropLayer -> GrainBackdropLayer(
        density = density,
        alpha = alpha,
        blend = blend.toToken(),
    )

    is StyleVignetteBackdropLayer -> VignetteBackdropLayer(
        strength = strength,
        alpha = alpha,
        blend = blend.toToken(),
    )

    is StyleGradientMeshBackdropLayer -> GradientMeshBackdropLayer(
        intensity = intensity,
        alpha = alpha,
        blend = blend.toToken(),
    )
}
