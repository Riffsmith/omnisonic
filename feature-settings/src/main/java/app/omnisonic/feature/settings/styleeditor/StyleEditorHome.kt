package app.omnisonic.feature.settings.styleeditor

import androidx.annotation.StringRes
import app.omnisonic.core.data.style.StyleRevision
import app.omnisonic.core.model.style.HomeSection
import app.omnisonic.feature.settings.R

/**
 * One Home row of the editor (TODO 7c): the section and its stored visibility.
 * [canMoveUp]/[canMoveDown] address the stored order — hidden entries keep their
 * position (`style-layout.md` §Home composition), exactly like the now-playing
 * editor rows, so a move is always one stored position and never invents a
 * second order. A move is offered only when the adjacent stored neighbour is
 * visible, so pressing it always changes what the user sees; hidden entries are
 * reached through Show, which exposes them at their stored position.
 */
data class StyleEditorHomeRow(
    val section: HomeSection,
    val visible: Boolean,
    val canMoveUp: Boolean,
    val canMoveDown: Boolean,
)

/**
 * The Home area's editor state (TODO 7c): the stored `home.sections` order split
 * into the rows the screen renders and the "Hidden rows" section, plus the
 * observed revision and the in-flight/failed command. It follows the same
 * `activeProfile` / `repository.changes` sources as the other cards, so a
 * committed write repaints this screen and the live Home feed together. No
 * control here is a gesture: reorder and hide/show are labelled buttons, and a
 * move is enabled only while its stored neighbour is visible.
 */
data class StyleEditorHomeState(
    val activeId: String? = null,
    val revision: StyleRevision? = null,
    val rows: List<StyleEditorHomeRow> = emptyList(),
    val hiddenRows: List<StyleEditorHomeRow> = emptyList(),
    val pending: Boolean = false,
    val failure: StyleEditorCommandFailure? = null,
)

@get:StringRes
internal val HomeSection.labelRes: Int
    get() = when (this) {
        HomeSection.RECENTLY_PLAYED -> R.string.style_editor_home_section_recently_played
        HomeSection.RECENTLY_ADDED -> R.string.style_editor_home_section_recently_added
        HomeSection.MOST_PLAYED -> R.string.style_editor_home_section_most_played
        HomeSection.FAVORITES -> R.string.style_editor_home_section_favorites
    }
