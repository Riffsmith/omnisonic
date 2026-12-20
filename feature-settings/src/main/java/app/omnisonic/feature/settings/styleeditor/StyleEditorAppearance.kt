package app.omnisonic.feature.settings.styleeditor

import app.omnisonic.core.data.style.StyleRevision
import app.omnisonic.core.model.style.ColorContrast
import app.omnisonic.core.model.style.ColorPalette
import app.omnisonic.core.model.style.ColorSource
import app.omnisonic.core.model.style.CornerRoundness
import app.omnisonic.core.model.style.QualityTier
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleFontFamilies
import app.omnisonic.style.DefaultStyleTokens
import app.omnisonic.style.StyleTokens

/** The three font roles the Text card exposes (D-117; lyrics stays D-15). */
enum class StyleEditorFontRole { TITLE, BODY, NAV }

/**
 * One writable Appearance field, with the document path its per-field reset
 * takes (`StyleResetScope.Field`, D-103). The paths use the decoder's dotted key
 * form (`docs/omnisonic/style/style-editor.md` §9).
 */
enum class StyleEditorAppearanceField(val path: String) {
    COLOR_SOURCE("app.colorSource"),
    SEED_COLOR("app.seedColor"),
    COLOR_PALETTE("app.colorPalette"),
    COLOR_CONTRAST("app.colorContrast"),
    CORNER_SCALE("app.cornerScale"),
    FONT_TITLE("app.fontFamilies.title"),
    FONT_BODY("app.fontFamilies.body"),
    FONT_NAV("app.fontFamilies.nav"),
    EFFECTS_QUALITY("app.effects.quality"),
}

/**
 * The merged derivation-base field values (D-82/D-103). A reset is offered only
 * when the current value differs from its base; for a built-in the base is the
 * built-in itself, so no reset is offered and no copy or empty write is created.
 */
data class StyleEditorAppearanceBase(
    val colorSource: ColorSource,
    val seedColor: String,
    val colorPalette: ColorPalette,
    val colorContrast: ColorContrast,
    val cornerScale: CornerRoundness,
    val fontFamilies: StyleFontFamilies,
    val effectsQuality: QualityTier,
)

/** Why an Appearance write did not land; kept typed so the screen never claims success. */
enum class StyleEditorAppearanceFailureKind { REJECTED, STALE, NOT_FOUND, FAILED, PARTIAL }

/**
 * The coordinator's typed result for one Appearance field, labelled with the
 * field it belongs to. `Saved` never produces one; every other shape does.
 */
data class StyleEditorAppearanceFailure(
    val field: StyleEditorAppearanceField,
    val kind: StyleEditorAppearanceFailureKind,
    val styleId: String,
    val message: String,
)

/**
 * The Appearance sub-screen state (D-117, TODO 5d screen reset): the resolved
 * values the three cards edit, the one live preview token set, the
 * derivation-base values the per-field reset restores, the observed revision a
 * write carries, the in-flight field and the last typed failure. It follows
 * `activeProfile`, `repository.changes` and the profile-backed token flow, so
 * an external switch repaints this screen exactly like the Styles screen.
 */
data class StyleEditorAppearanceState(
    val activeId: String? = null,
    val revision: StyleRevision? = null,
    val colorSource: ColorSource = ColorSource.SYSTEM,
    val seedColor: String = StyleApp.DEFAULT_SEED_COLOR,
    val colorPalette: ColorPalette = ColorPalette.TONAL_SPOT,
    val colorContrast: ColorContrast = ColorContrast.STANDARD,
    val cornerScale: CornerRoundness = CornerRoundness.DEFAULT,
    val fontFamilies: StyleFontFamilies = StyleFontFamilies(),
    val effectsQuality: QualityTier = QualityTier.AUTO,
    val previewTokens: StyleTokens = DefaultStyleTokens,
    val base: StyleEditorAppearanceBase? = null,
    val canResetScreen: Boolean = false,
    val pendingField: StyleEditorAppearanceField? = null,
    val failure: StyleEditorAppearanceFailure? = null,
    val screenPending: Boolean = false,
    val screenFailure: StyleEditorCommandFailure? = null,
) {
    fun currentFontFamily(role: StyleEditorFontRole): String? = when (role) {
        StyleEditorFontRole.TITLE -> fontFamilies.title
        StyleEditorFontRole.BODY -> fontFamilies.body
        StyleEditorFontRole.NAV -> fontFamilies.nav
    }

    fun fieldForFontRole(role: StyleEditorFontRole): StyleEditorAppearanceField = when (role) {
        StyleEditorFontRole.TITLE -> StyleEditorAppearanceField.FONT_TITLE
        StyleEditorFontRole.BODY -> StyleEditorAppearanceField.FONT_BODY
        StyleEditorFontRole.NAV -> StyleEditorAppearanceField.FONT_NAV
    }

    /**
     * D-103: a field-level reset is offered only when the value actually differs
     * from the merged base. A built-in is its own base, so this is false there
     * and the screen offers no action that would create a copy or write nothing.
     */
    fun canReset(field: StyleEditorAppearanceField): Boolean {
        val base = base ?: return false
        if (activeId == null) return false
        return when (field) {
            StyleEditorAppearanceField.COLOR_SOURCE -> colorSource != base.colorSource
            StyleEditorAppearanceField.SEED_COLOR ->
                !seedColor.equals(base.seedColor, ignoreCase = true)
            StyleEditorAppearanceField.COLOR_PALETTE -> colorPalette != base.colorPalette
            StyleEditorAppearanceField.COLOR_CONTRAST -> colorContrast != base.colorContrast
            StyleEditorAppearanceField.CORNER_SCALE -> cornerScale != base.cornerScale
            StyleEditorAppearanceField.FONT_TITLE -> fontFamilies.title != base.fontFamilies.title
            StyleEditorAppearanceField.FONT_BODY -> fontFamilies.body != base.fontFamilies.body
            StyleEditorAppearanceField.FONT_NAV -> fontFamilies.nav != base.fontFamilies.nav
            StyleEditorAppearanceField.EFFECTS_QUALITY -> effectsQuality != base.effectsQuality
        }
    }
}
