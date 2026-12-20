package app.omnisonic.feature.settings.styleeditor

import androidx.annotation.StringRes
import app.omnisonic.core.data.style.StyleRevision
import app.omnisonic.feature.settings.R
import app.omnisonic.style.LibraryList
import app.omnisonic.style.ResolvedListGeometry

/** Which orientation a column stepper writes (`pages.<list>.columns.<side>`). */
enum class StyleEditorLibraryOrientation { PORTRAIT, LANDSCAPE }

/**
 * One Library list row of the editor (TODO 7c): the list and its stored column
 * pair. Both orientations are shown side by side because the document stores
 * them independently (`style-schema.md` §1.4) and the Library screens resolve
 * one of them per orientation.
 */
data class StyleEditorLibraryRow(
    val list: LibraryList,
    val portraitColumns: Int,
    val landscapeColumns: Int,
) {
    fun columnsFor(orientation: StyleEditorLibraryOrientation): Int = when (orientation) {
        StyleEditorLibraryOrientation.PORTRAIT -> portraitColumns
        StyleEditorLibraryOrientation.LANDSCAPE -> landscapeColumns
    }

    /** A stepper is offered only where the step changes the stored value. */
    fun canStep(orientation: StyleEditorLibraryOrientation, offset: Int): Boolean {
        if (offset != -1 && offset != 1) return false
        val next = columnsFor(orientation) + offset
        return next in ResolvedListGeometry.RENDERABLE_COLUMNS
    }
}

/**
 * The Library area's editor state (TODO 7c): one row per list whose grid the
 * app renders, in `LibraryList` order. [SONGS] is absent by construction
 * (D-102/F-20): the Songs screen is a row list that ignores column count, so a
 * stepper for it would be a dead control. Rows read the stored `pages` values
 * through `:style`; the same write repaints the Library screens and the hub
 * through `tokens.library`.
 */
data class StyleEditorLibraryState(
    val activeId: String? = null,
    val revision: StyleRevision? = null,
    val rows: List<StyleEditorLibraryRow> = emptyList(),
    val pending: Boolean = false,
    val failure: StyleEditorCommandFailure? = null,
)

/** The lists with a rendered grid; Songs is forward-compatible only (D-102). */
internal val StyleEditorLibraryLists: List<LibraryList> = listOf(
    LibraryList.ALBUMS,
    LibraryList.ARTISTS,
    LibraryList.GENRES,
    LibraryList.PLAYLISTS,
)

@get:StringRes
internal val LibraryList.labelRes: Int
    get() = when (this) {
        LibraryList.ALBUMS -> R.string.style_editor_library_list_albums
        LibraryList.ARTISTS -> R.string.style_editor_library_list_artists
        LibraryList.GENRES -> R.string.style_editor_library_list_genres
        LibraryList.PLAYLISTS -> R.string.style_editor_library_list_playlists
        LibraryList.SONGS -> R.string.style_editor_library_list_songs
    }

@get:StringRes
internal val StyleEditorLibraryOrientation.labelRes: Int
    get() = when (this) {
        StyleEditorLibraryOrientation.PORTRAIT -> R.string.style_editor_library_portrait
        StyleEditorLibraryOrientation.LANDSCAPE -> R.string.style_editor_library_landscape
    }
