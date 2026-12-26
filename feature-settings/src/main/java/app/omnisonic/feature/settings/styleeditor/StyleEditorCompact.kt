package app.omnisonic.feature.settings.styleeditor

import app.omnisonic.core.data.style.StyleRevision
import app.omnisonic.core.model.style.CompactPlayerSize
import app.omnisonic.core.model.style.StyleColorChoice
import app.omnisonic.core.model.style.StyleColorRole
import app.omnisonic.core.model.style.StyleCompactGeometry
import app.omnisonic.core.model.style.StyleSeek
import app.omnisonic.core.model.style.StyleThumbnail
import app.omnisonic.core.model.style.ThumbnailRotation
import app.omnisonic.core.model.style.ThumbnailShape
import app.omnisonic.style.CompactPlayerCapabilities

internal const val COMPACT_MARGIN_STEP_DP: Float = 4f
internal val COMPACT_MARGIN_RANGE: ClosedFloatingPointRange<Float> = 0f..64f
internal const val COMPACT_CORNER_STEP_DP: Float = 4f
internal val COMPACT_CORNER_RANGE: ClosedFloatingPointRange<Float> = 0f..48f
internal const val COMPACT_THUMBNAIL_CORNER_STEP: Float = 5f
internal val COMPACT_THUMBNAIL_CORNER_RANGE: ClosedFloatingPointRange<Float> = 0f..50f
internal const val COMPACT_SEEK_STEP_SECONDS: Int = 5
internal val COMPACT_SEEK_RANGE: IntRange = 5..60

/**
 * One writable Compact player field, with the document path its per-field
 * reset takes (`StyleResetScope.Field`, D-103, `style-editor.md`). Role/hex
 * resets address the whole colour object because the base may carry no
 * override at all.
 */
enum class StyleEditorCompactField(val path: String?) {
    SIZE("nowPlaying.compact.geometry.size"),
    MARGIN_TOP("nowPlaying.compact.geometry.margins.top"),
    MARGIN_START("nowPlaying.compact.geometry.margins.start"),
    MARGIN_END("nowPlaying.compact.geometry.margins.end"),
    MARGIN_BOTTOM("nowPlaying.compact.geometry.margins.bottom"),
    CORNER_RADIUS("nowPlaying.compact.geometry.cornerRadiusDp"),
    LEFT_HANDED("nowPlaying.compact.geometry.leftHanded"),
    THUMBNAIL_SHAPE("nowPlaying.compact.thumbnail.shape"),
    THUMBNAIL_CORNER("nowPlaying.compact.thumbnail.cornerPercent"),
    THUMBNAIL_CLICK_TOGGLES("nowPlaying.compact.thumbnail.clickTogglesPlayPause"),
    THUMBNAIL_PAUSE_BUTTON("nowPlaying.compact.thumbnail.showPauseButton"),
    THUMBNAIL_ROTATION("nowPlaying.compact.thumbnail.rotation"),
    BUTTON_COLOR("nowPlaying.compact.buttonColor"),
    BUTTON_COLOR_ROLE("nowPlaying.compact.buttonColor.role"),
    BUTTON_COLOR_HEX("nowPlaying.compact.buttonColor.customHex"),
    PROGRESS_COLOR("nowPlaying.compact.progress.color"),
    PROGRESS_COLOR_ROLE("nowPlaying.compact.progress.color.role"),
    PROGRESS_COLOR_HEX("nowPlaying.compact.progress.color.customHex"),
    PROGRESS_INVERT("nowPlaying.compact.progress.invertColors"),
    SEEK_BACK("nowPlaying.compact.seek.backSeconds"),
    SEEK_FORWARD("nowPlaying.compact.seek.forwardSeconds"),
    ;

    val resetPath: String
        get() = when (this) {
            BUTTON_COLOR, BUTTON_COLOR_ROLE, BUTTON_COLOR_HEX -> "nowPlaying.compact.buttonColor"
            PROGRESS_COLOR, PROGRESS_COLOR_ROLE, PROGRESS_COLOR_HEX ->
                "nowPlaying.compact.progress.color"

            else -> requireNotNull(path)
        }
}

/** The derivation-base compact chrome values a per-field reset restores. */
data class StyleEditorCompactBase(
    val geometry: StyleCompactGeometry = StyleCompactGeometry(),
    val thumbnail: StyleThumbnail = StyleThumbnail(),
    val seek: StyleSeek = StyleSeek(),
    val buttonColor: StyleColorChoice? = null,
    val progressColor: StyleColorChoice? = null,
    val progressInvertColors: Boolean = false,
)

/** Why a Compact player write did not land, typed so the card never claims success. */
data class StyleEditorCompactFailure(
    val field: StyleEditorCompactField?,
    val kind: StyleEditorAppearanceFailureKind,
    val styleId: String,
    val message: String,
)

/**
 * The Compact player card state: the stored compact chrome plus the selected
 * surface (the card is visible only on COMPACT), the observed revision a write
 * carries, the derivation base a reset restores, the in-flight field and the
 * typed failure. It follows the same projection as the other editor cards, so
 * an external switch and every committed write repaint it.
 */
data class StyleEditorCompactState(
    val activeId: String? = null,
    val revision: StyleRevision? = null,
    val surface: StyleEditorPlayerSurface = StyleEditorPlayerSurface.COMPACT,
    val geometry: StyleCompactGeometry = StyleCompactGeometry(),
    val thumbnail: StyleThumbnail = StyleThumbnail(),
    val seek: StyleSeek = StyleSeek(),
    val buttonColor: StyleColorChoice? = null,
    val progressColor: StyleColorChoice? = null,
    val progressInvertColors: Boolean = false,
    val base: StyleEditorCompactBase? = null,
    val pendingField: StyleEditorCompactField? = null,
    val failure: StyleEditorCompactFailure? = null,
    /** Renderer support for the compact chrome, used to gate the controls. */
    val capabilities: CompactPlayerCapabilities = CompactPlayerCapabilities(),
) {

    /** A reset is offered only when the field differs from the derivation base. */
    fun canReset(field: StyleEditorCompactField): Boolean {
        val base = base ?: return false
        if (activeId == null) return false
        return when (field) {
            StyleEditorCompactField.SIZE -> geometry.size != base.geometry.size
            StyleEditorCompactField.MARGIN_TOP -> geometry.margins.top != base.geometry.margins.top
            StyleEditorCompactField.MARGIN_START -> geometry.margins.start != base.geometry.margins.start
            StyleEditorCompactField.MARGIN_END -> geometry.margins.end != base.geometry.margins.end
            StyleEditorCompactField.MARGIN_BOTTOM -> geometry.margins.bottom != base.geometry.margins.bottom
            StyleEditorCompactField.CORNER_RADIUS -> geometry.cornerRadiusDp != base.geometry.cornerRadiusDp
            StyleEditorCompactField.LEFT_HANDED -> geometry.leftHanded != base.geometry.leftHanded
            StyleEditorCompactField.THUMBNAIL_SHAPE -> thumbnail.shape != base.thumbnail.shape
            StyleEditorCompactField.THUMBNAIL_CORNER ->
                thumbnail.cornerPercent != base.thumbnail.cornerPercent

            StyleEditorCompactField.THUMBNAIL_CLICK_TOGGLES ->
                thumbnail.clickTogglesPlayPause != base.thumbnail.clickTogglesPlayPause

            StyleEditorCompactField.THUMBNAIL_PAUSE_BUTTON ->
                thumbnail.showPauseButton != base.thumbnail.showPauseButton

            StyleEditorCompactField.THUMBNAIL_ROTATION -> thumbnail.rotation != base.thumbnail.rotation
            StyleEditorCompactField.BUTTON_COLOR,
            StyleEditorCompactField.BUTTON_COLOR_ROLE,
            StyleEditorCompactField.BUTTON_COLOR_HEX,
            -> buttonColor != base.buttonColor

            StyleEditorCompactField.PROGRESS_COLOR,
            StyleEditorCompactField.PROGRESS_COLOR_ROLE,
            StyleEditorCompactField.PROGRESS_COLOR_HEX,
            -> progressColor != base.progressColor

            StyleEditorCompactField.PROGRESS_INVERT -> progressInvertColors != base.progressInvertColors
            StyleEditorCompactField.SEEK_BACK -> seek.backSeconds != base.seek.backSeconds
            StyleEditorCompactField.SEEK_FORWARD -> seek.forwardSeconds != base.seek.forwardSeconds
        }
    }
}

/** Callbacks the Now playing area hands the Compact player card. */
data class StyleEditorCompactCallbacks(
    val onSetSize: (CompactPlayerSize) -> Unit = {},
    val onStepMargin: (StyleEditorCompactField, Int) -> Unit = { _, _ -> },
    val onStepCornerRadius: (Int) -> Unit = {},
    val onSetLeftHanded: (Boolean) -> Unit = {},
    val onSetThumbnailShape: (ThumbnailShape) -> Unit = {},
    val onStepThumbnailCorner: (Int) -> Unit = {},
    val onSetThumbnailClickToggle: (Boolean) -> Unit = {},
    val onSetThumbnailShowPause: (Boolean) -> Unit = {},
    val onSetThumbnailRotation: (ThumbnailRotation) -> Unit = {},
    val onSetButtonColorRole: (StyleColorRole?) -> Unit = {},
    val onSetButtonColorHex: (String) -> Unit = {},
    val onSetProgressColorRole: (StyleColorRole?) -> Unit = {},
    val onSetProgressColorHex: (String) -> Unit = {},
    val onSetProgressInvert: (Boolean) -> Unit = {},
    val onStepSeekBack: (Int) -> Unit = {},
    val onStepSeekForward: (Int) -> Unit = {},
    val onResetField: (StyleEditorCompactField) -> Unit = {},
)
