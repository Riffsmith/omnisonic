package app.omnisonic.feature.settings.styleeditor

import androidx.annotation.StringRes
import app.omnisonic.core.data.style.StyleRevision
import app.omnisonic.core.model.style.BackdropAnchor
import app.omnisonic.core.model.style.BackdropBlendMode
import app.omnisonic.core.model.style.BackdropBlurExtent
import app.omnisonic.core.model.style.BackdropColor
import app.omnisonic.core.model.style.BackdropExtent
import app.omnisonic.core.model.style.QualityTier
import app.omnisonic.core.model.style.StyleAlbumArtBackdropLayer
import app.omnisonic.core.model.style.StyleBackdrop
import app.omnisonic.core.model.style.StyleBackdropLayer
import app.omnisonic.core.model.style.StyleBlurBackdropLayer
import app.omnisonic.core.model.style.StyleGradientBackdropLayer
import app.omnisonic.core.model.style.StyleGradientMeshBackdropLayer
import app.omnisonic.core.model.style.StyleGrainBackdropLayer
import app.omnisonic.core.model.style.StyleSolidBackdropLayer
import app.omnisonic.core.model.style.StyleVignetteBackdropLayer
import app.omnisonic.feature.settings.R
import app.omnisonic.style.AlbumArtBackdropLayer
import app.omnisonic.style.BackdropBlend
import app.omnisonic.style.BackdropBlurScope
import app.omnisonic.style.BackdropColorRole
import app.omnisonic.style.BackdropGradientAnchor
import app.omnisonic.style.BackdropLayer
import app.omnisonic.style.BackdropLayerType
import app.omnisonic.style.BackdropScope
import app.omnisonic.style.BackdropStack
import app.omnisonic.style.BlurBackdropLayer
import app.omnisonic.style.DefaultBackdropStacks
import app.omnisonic.style.EffectsQuality
import app.omnisonic.style.GradientBackdropLayer
import app.omnisonic.style.GradientMeshBackdropLayer
import app.omnisonic.style.GrainBackdropLayer
import app.omnisonic.style.SolidBackdropLayer
import app.omnisonic.style.VignetteBackdropLayer
import app.omnisonic.style.renderPlan

/**
 * The background presets the now-playing editor offers (TODO 8e2, D-13/D-101).
 * A preset names one complete [BackdropStack] from [DefaultBackdropStacks], the
 * same values 8e1's renderer paints, so the card can never invent a stack the
 * renderer has no paint path for. [SUBTLE] is the shipped default and is stored
 * as an absent `nowPlaying.background` (`null`), which keeps the resolver's
 * default stack the single source for the default look (`style-schema.md` §1.5).
 */
enum class StyleEditorBackgroundPreset(@StringRes val labelRes: Int) {
    SUBTLE(R.string.style_editor_background_preset_subtle),
    SOLID(R.string.style_editor_background_preset_solid),
    GRADIENT(R.string.style_editor_background_preset_gradient),
    ART_BLURRED(R.string.style_editor_background_preset_art_blurred),
    CARD(R.string.style_editor_background_preset_card),
    FULL_BAR(R.string.style_editor_background_preset_full_bar),
    ;

    /** The complete preset stack, exactly what the renderer resolves. */
    fun stack(): BackdropStack = when (this) {
        SUBTLE -> DefaultBackdropStacks.SUBTLE
        SOLID -> DefaultBackdropStacks.SOLID
        GRADIENT -> DefaultBackdropStacks.GRADIENT
        ART_BLURRED -> DefaultBackdropStacks.ART_BLURRED
        CARD -> DefaultBackdropStacks.CARD
        FULL_BAR -> DefaultBackdropStacks.FULL_BAR
    }

    /** The document value to store; `null` for the default stack. */
    fun document(): StyleBackdrop? =
        if (this == SUBTLE) null else stack().toStyleBackdrop()

    /**
     * Layers 8e1's renderer reports as unavailable at this quality tier and API
     * level (`BackdropRenderPlan.unsupported`). They are a documented
     * degradation, never silent: the card marks the preset instead of hiding it.
     */
    fun degradedLayerTypes(quality: QualityTier, apiLevel: Int): List<BackdropLayerType> =
        stack()
            .renderPlan(quality.asEffectsQuality(), apiLevel)
            .unsupported
            .map { it.type }
            .distinct()

    /**
     * True when every layer the plan keeps has a paint path and nothing is left
     * undrawable (a layer with no paint path would surface as an `unsupported`
     * entry that the API floor does not explain).
     */
    fun isRenderable(apiLevel: Int): Boolean {
        val plan = stack().renderPlan(EffectsQuality.HIGH, apiLevel)
        val floorDrops = plan.unsupported.all { !it.supportedOn(apiLevel) }
        val drawsEveryKeptLayer = plan.paints.isNotEmpty() &&
            plan.paints.none { it.source == app.omnisonic.style.BackdropPaintSource.BLUR_OVER_PRECEDING && it.blursPrecedingLayers == 0 }
        return floorDrops && drawsEveryKeptLayer
    }
}

/** The preset whose stored document equals [background], or null for a custom stack. */
fun backgroundPresetFor(background: StyleBackdrop?): StyleEditorBackgroundPreset? =
    StyleEditorBackgroundPreset.entries.firstOrNull { it.document() == background }

/** Which background-card write is in flight; the reset is a third command. */
enum class StyleEditorBackgroundField { PRESET, LEGIBILITY_SHIELD, RESET }

/**
 * Why a background-card write did not land, typed so the card never renders a
 * failed write as applied. The failure kinds are the shared coordinator shapes
 * the Appearance card already uses.
 */
data class StyleEditorBackgroundFailure(
    val field: StyleEditorBackgroundField,
    val kind: StyleEditorAppearanceFailureKind,
    val styleId: String,
    val message: String,
)

/**
 * The Now playing area's background card state (TODO 8e2): the stored
 * `nowPlaying.background`, the preset it corresponds to, the stack the renderer
 * actually resolves from the live token flow, the effects quality that decides
 * which presets degrade, the legibility-shield consumer value, the observed
 * revision a write carries, and the base background a reset restores. It
 * follows the same `activeProfile` / token flow / `repository.changes` sources
 * as the Appearance card, so an external switch repaints it.
 */
data class StyleEditorBackgroundState(
    val activeId: String? = null,
    val revision: StyleRevision? = null,
    val background: StyleBackdrop? = null,
    val selectedPreset: StyleEditorBackgroundPreset? = null,
    val resolvedStack: BackdropStack = DefaultBackdropStacks.SUBTLE,
    val effectsQuality: QualityTier = QualityTier.AUTO,
    val legibilityShield: Boolean = true,
    val baseBackground: StyleBackdrop? = null,
    /** The recorded derivation base, or the style itself for a built-in. */
    val recordedBaseId: String? = null,
    /** True when a user style has no recorded base: reset must ask, never assume. */
    val baseChoiceRequired: Boolean = false,
    /**
     * T8R-E6: the derivation metadata records a base that no longer reads — a
     * deleted built-in, a damaged file or a failing read. It is distinct from
     * [baseChoiceRequired] (no metadata): reset is still unavailable, but the
     * card offers explicit reselection and says why instead of dead-ending.
     */
    val recordedBaseUnreadable: Boolean = false,
    val resetBaseChoices: List<StyleEditorResetBaseChoice> = emptyList(),
    val canResetBackground: Boolean = false,
    val pendingField: StyleEditorBackgroundField? = null,
    val failure: StyleEditorBackgroundFailure? = null,
) {
    fun degradedTypes(
        preset: StyleEditorBackgroundPreset,
        apiLevel: Int,
    ): List<BackdropLayerType> = preset.degradedLayerTypes(effectsQuality, apiLevel)

    /**
     * T8E2-001: what the *active* stack cannot draw at this quality/API level,
     * independent of whether it matches a preset. An imported or shipped custom
     * stack (Artwork Player) is therefore reported exactly like a preset.
     */
    fun activeDegradedTypes(apiLevel: Int): List<BackdropLayerType> =
        resolvedStack
            .renderPlan(effectsQuality.asEffectsQuality(), apiLevel)
            .unsupported
            .map { it.type }
            .distinct()

    /** The stored background is neither absent nor one of the six presets. */
    val isCustomBackground: Boolean
        get() = background != null && selectedPreset == null
}

/** One explicit base a metadata-less reset can restore the background from. */
data class StyleEditorResetBaseChoice(
    val id: String,
    val name: String,
)

/** Quality tier → the renderer's effect tier (same mapping as the resolver). */
internal fun QualityTier.asEffectsQuality(): EffectsQuality = when (this) {
    QualityTier.AUTO -> EffectsQuality.AUTO
    QualityTier.LOW -> EffectsQuality.LOW
    QualityTier.HIGH -> EffectsQuality.HIGH
}

private fun BackdropStack.toStyleBackdrop(): StyleBackdrop = StyleBackdrop(
    extent = when (scope) {
        BackdropScope.NOW_PLAYING -> BackdropExtent.NOW_PLAYING
        BackdropScope.FULL_SCREEN -> BackdropExtent.FULL_SCREEN
    },
    layers = layers.map { it.toStyleLayer() },
)

private fun BackdropLayer.toStyleLayer(): StyleBackdropLayer = when (this) {
    is SolidBackdropLayer -> StyleSolidBackdropLayer(
        color = colorRole.toStyleColor(),
        alpha = alpha,
        blend = blend.toStyleBlend(),
    )

    is GradientBackdropLayer -> StyleGradientBackdropLayer(
        anchor = anchor.toStyleAnchor(),
        startColor = startColorRole.toStyleColor(),
        endColor = endColorRole.toStyleColor(),
        artTint = artTint,
        alpha = alpha,
        blend = blend.toStyleBlend(),
    )

    is AlbumArtBackdropLayer -> StyleAlbumArtBackdropLayer(
        scale = scale,
        alpha = alpha,
        blend = blend.toStyleBlend(),
    )

    is BlurBackdropLayer -> StyleBlurBackdropLayer(
        radiusDp = radiusDp.value,
        extent = scope.toStyleBlurExtent(),
        alpha = alpha,
        blend = blend.toStyleBlend(),
    )

    is GrainBackdropLayer -> StyleGrainBackdropLayer(
        density = density,
        alpha = alpha,
        blend = blend.toStyleBlend(),
    )

    is VignetteBackdropLayer -> StyleVignetteBackdropLayer(
        strength = strength,
        alpha = alpha,
        blend = blend.toStyleBlend(),
    )

    is GradientMeshBackdropLayer -> StyleGradientMeshBackdropLayer(
        intensity = intensity,
        alpha = alpha,
        blend = blend.toStyleBlend(),
    )
}

private fun BackdropColorRole.toStyleColor(): BackdropColor = when (this) {
    BackdropColorRole.BACKGROUND -> BackdropColor.BACKGROUND
    BackdropColorRole.SURFACE -> BackdropColor.SURFACE
    BackdropColorRole.SURFACE_DIM -> BackdropColor.SURFACE_DIM
    BackdropColorRole.SURFACE_CONTAINER_LOW -> BackdropColor.SURFACE_CONTAINER_LOW
    BackdropColorRole.SURFACE_CONTAINER -> BackdropColor.SURFACE_CONTAINER
    BackdropColorRole.SURFACE_CONTAINER_HIGH -> BackdropColor.SURFACE_CONTAINER_HIGH
    BackdropColorRole.SCRIM -> BackdropColor.SCRIM
    BackdropColorRole.PRIMARY -> BackdropColor.PRIMARY
}

private fun BackdropGradientAnchor.toStyleAnchor(): BackdropAnchor = when (this) {
    BackdropGradientAnchor.TOP -> BackdropAnchor.TOP
    BackdropGradientAnchor.BOTTOM -> BackdropAnchor.BOTTOM
    BackdropGradientAnchor.TOP_AND_BOTTOM -> BackdropAnchor.TOP_AND_BOTTOM
    BackdropGradientAnchor.START -> BackdropAnchor.START
    BackdropGradientAnchor.END -> BackdropAnchor.END
    BackdropGradientAnchor.START_AND_END -> BackdropAnchor.START_AND_END
}

private fun BackdropBlurScope.toStyleBlurExtent(): BackdropBlurExtent = when (this) {
    BackdropBlurScope.NOW_PLAYING -> BackdropBlurExtent.NOW_PLAYING
    BackdropBlurScope.NAV_BAR -> BackdropBlurExtent.NAV_BAR
    BackdropBlurScope.FULL_SCREEN -> BackdropBlurExtent.FULL_SCREEN
}

private fun BackdropBlend.toStyleBlend(): BackdropBlendMode = when (this) {
    BackdropBlend.NORMAL -> BackdropBlendMode.NORMAL
    BackdropBlend.MULTIPLY -> BackdropBlendMode.MULTIPLY
    BackdropBlend.SCREEN -> BackdropBlendMode.SCREEN
    BackdropBlend.OVERLAY -> BackdropBlendMode.OVERLAY
}
