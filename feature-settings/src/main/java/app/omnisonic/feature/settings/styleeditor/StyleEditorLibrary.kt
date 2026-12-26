package app.omnisonic.feature.settings.styleeditor

import androidx.annotation.StringRes
import app.omnisonic.core.data.style.StyleRevision
import app.omnisonic.core.model.style.HeaderThumbnailStyle
import app.omnisonic.core.model.style.RowInfoField
import app.omnisonic.core.model.style.StyleCollapsedDefaults
import app.omnisonic.core.model.style.StyleHeaderThumbnails
import app.omnisonic.core.model.style.StylePages
import app.omnisonic.feature.settings.R
import app.omnisonic.style.LibraryList
import app.omnisonic.style.ResolvedListGeometry
import app.omnisonic.style.columnsFor
import app.omnisonic.style.spacingFor
import kotlin.math.round

/** Which orientation a stepper writes (`pages.<list>.<field>.<side>`). */
enum class StyleEditorLibraryOrientation { PORTRAIT, LANDSCAPE }

internal val StyleEditorLibraryOrientation.jsonKey: String
    get() = when (this) {
        StyleEditorLibraryOrientation.PORTRAIT -> "portrait"
        StyleEditorLibraryOrientation.LANDSCAPE -> "landscape"
    }

/**
 * The document key of one list surface. The stored names are camelCase for the
 * five detail surfaces, so the enum name is not a safe path segment.
 */
internal val LibraryList.documentKey: String
    get() = when (this) {
        LibraryList.ALBUMS -> "albums"
        LibraryList.ARTISTS -> "artists"
        LibraryList.GENRES -> "genres"
        LibraryList.PLAYLISTS -> "playlists"
        LibraryList.SONGS -> "songs"
        LibraryList.ALBUM_TRACKS -> "albumTracks"
        LibraryList.ARTIST_ALBUMS -> "artistAlbums"
        LibraryList.ARTIST_SONGS -> "artistSongs"
        LibraryList.GENRE_SONGS -> "genreSongs"
        LibraryList.PLAYLIST_TRACKS -> "playlistTracks"
    }

/** One Library list row of the editor: its stored portrait/landscape columns. */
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

/** One Library row surface and its stored portrait/landscape spacing values. */
data class StyleEditorLibrarySpacingRow(
    val list: LibraryList,
    val portraitSpacing: Float,
    val landscapeSpacing: Float,
) {
    fun spacingFor(orientation: StyleEditorLibraryOrientation): Float = when (orientation) {
        StyleEditorLibraryOrientation.PORTRAIT -> portraitSpacing
        StyleEditorLibraryOrientation.LANDSCAPE -> landscapeSpacing
    }

    fun canStep(orientation: StyleEditorLibraryOrientation, offset: Int): Boolean {
        if (offset != -1 && offset != 1) return false
        val current = spacingFor(orientation)
        val next = current + offset
        val bounds = ResolvedListGeometry.RENDERABLE_SPACING
        return next >= bounds.start.value && next <= bounds.endInclusive.value && next != current
    }
}

/** One detail header that carries resolved thumbnail art. */
enum class StyleEditorLibraryHeader(
    @StringRes val labelRes: Int,
    val key: String,
) {
    ALBUM(R.string.style_editor_library_header_album, "album"),
    ARTIST(R.string.style_editor_library_header_artist, "artist"),
    GENRE(R.string.style_editor_library_header_genre, "genre"),
    PLAYLIST(R.string.style_editor_library_header_playlist, "playlist"),
}

/** One artist-page section with a style-level collapsed default. */
enum class StyleEditorLibraryCollapsedSection(
    @StringRes val labelRes: Int,
    val key: String,
) {
    ARTIST_ALBUMS(R.string.style_editor_library_collapsed_artist_albums, "artistAlbums"),
    ARTIST_SONGS(R.string.style_editor_library_collapsed_artist_songs, "artistSongs"),
}

/** One resettable Library control and the dotted document path it restores. */
sealed interface StyleEditorLibraryResetField {
    val path: String

    data class Column(
        val list: LibraryList,
        val orientation: StyleEditorLibraryOrientation,
    ) : StyleEditorLibraryResetField {
        override val path: String
            get() = "pages.${list.documentKey}.columns.${orientation.jsonKey}"
    }

    data class Spacing(
        val list: LibraryList,
        val orientation: StyleEditorLibraryOrientation,
    ) : StyleEditorLibraryResetField {
        override val path: String
            get() = "pages.${list.documentKey}.spacingDp.${orientation.jsonKey}"
    }

    data class HeaderThumbnail(val header: StyleEditorLibraryHeader) : StyleEditorLibraryResetField {
        override val path: String get() = "pages.headerThumbnails.${header.key}"
    }

    data class Collapsed(val section: StyleEditorLibraryCollapsedSection) : StyleEditorLibraryResetField {
        override val path: String get() = "pages.collapsed.${section.key}"
    }

    data object ShowItemCount : StyleEditorLibraryResetField {
        override val path: String get() = "pages.chrome.showItemCount"
    }

    data object SongInfo : StyleEditorLibraryResetField {
        override val path: String get() = "pages.metadata.songInfo"
    }
}

/**
 * The Library area's editor state: list columns, row spacing, header
 * thumbnails, collapsed defaults, list chrome and row metadata, plus the
 * derivation-base values the per-control resets compare against. A built-in is
 * its own base, so no reset is offered there and no copy or empty write is
 * created.
 */
data class StyleEditorLibraryState(
    val activeId: String? = null,
    val revision: StyleRevision? = null,
    val rows: List<StyleEditorLibraryRow> = emptyList(),
    val spacingRows: List<StyleEditorLibrarySpacingRow> = emptyList(),
    val headerThumbnails: StyleHeaderThumbnails = StyleHeaderThumbnails(),
    val collapsed: StyleCollapsedDefaults = StyleCollapsedDefaults(),
    val showItemCount: Boolean = true,
    val songInfo: List<RowInfoField> = emptyList(),
    val pages: StylePages = StylePages(),
    val base: StylePages? = null,
    val pending: Boolean = false,
    val failure: StyleEditorCommandFailure? = null,
) {
    fun canReset(field: StyleEditorLibraryResetField): Boolean {
        val base = base ?: return false
        if (activeId == null) return false
        return when (field) {
            is StyleEditorLibraryResetField.Column ->
                pages.columnsFor(field.list, field.orientation == StyleEditorLibraryOrientation.LANDSCAPE) !=
                    base.columnsFor(field.list, field.orientation == StyleEditorLibraryOrientation.LANDSCAPE)

            is StyleEditorLibraryResetField.Spacing ->
                pages.spacingFor(field.list, field.orientation == StyleEditorLibraryOrientation.LANDSCAPE) !=
                    base.spacingFor(field.list, field.orientation == StyleEditorLibraryOrientation.LANDSCAPE)

            is StyleEditorLibraryResetField.HeaderThumbnail ->
                headerThumbnails.styleFor(field.header) != base.headerThumbnails.styleFor(field.header)

            is StyleEditorLibraryResetField.Collapsed ->
                collapsed.isCollapsed(field.section) != base.collapsed.isCollapsed(field.section)

            StyleEditorLibraryResetField.ShowItemCount -> showItemCount != base.chrome.showItemCount
            StyleEditorLibraryResetField.SongInfo -> songInfo != base.metadata.songInfo
        }
    }

    val canResetLibrary: Boolean
        get() = activeId != null && base != null && pages != base

    fun songInfoSlot(index: Int): RowInfoField? = songInfo.getOrNull(index)

    /** Options for one picker: None plus every field not already used by the other slot. */
    fun songInfoOptions(index: Int): List<RowInfoField?> {
        val other = songInfoSlot(if (index == 0) 1 else 0)
        return listOf<RowInfoField?>(null) + RowInfoField.entries.filter { it != other }
    }

    fun songInfoWithSlot(index: Int, field: RowInfoField?): List<RowInfoField> {
        val slots = arrayOfNulls<RowInfoField>(2)
        songInfo.take(2).forEachIndexed { at, value -> slots[at] = value }
        slots[index.coerceIn(0, 1)] = field
        return slots.filterNotNull().distinct()
    }
}

/** The lists with a rendered grid; Songs is forward-compatible only (D-102). */
internal val StyleEditorLibraryLists: List<LibraryList> = listOf(
    LibraryList.ALBUMS,
    LibraryList.ARTISTS,
    LibraryList.GENRES,
    LibraryList.PLAYLISTS,
)

/** The nine surfaces whose spacing drives row padding or the artist strip gap. */
internal val StyleEditorLibrarySpacingLists: List<LibraryList> =
    LibraryList.entries.filter { it != LibraryList.SONGS }

internal val StyleEditorLibraryHeaders: List<StyleEditorLibraryHeader> =
    StyleEditorLibraryHeader.entries

internal val StyleEditorLibraryCollapsedSections: List<StyleEditorLibraryCollapsedSection> =
    StyleEditorLibraryCollapsedSection.entries

internal fun StyleHeaderThumbnails.styleFor(header: StyleEditorLibraryHeader): HeaderThumbnailStyle =
    when (header) {
        StyleEditorLibraryHeader.ALBUM -> album
        StyleEditorLibraryHeader.ARTIST -> artist
        StyleEditorLibraryHeader.GENRE -> genre
        StyleEditorLibraryHeader.PLAYLIST -> playlist
    }

internal fun StyleHeaderThumbnails.withStyle(
    header: StyleEditorLibraryHeader,
    style: HeaderThumbnailStyle,
): StyleHeaderThumbnails = when (header) {
    StyleEditorLibraryHeader.ALBUM -> copy(album = style)
    StyleEditorLibraryHeader.ARTIST -> copy(artist = style)
    StyleEditorLibraryHeader.GENRE -> copy(genre = style)
    StyleEditorLibraryHeader.PLAYLIST -> copy(playlist = style)
}

internal fun StyleCollapsedDefaults.isCollapsed(section: StyleEditorLibraryCollapsedSection): Boolean =
    when (section) {
        StyleEditorLibraryCollapsedSection.ARTIST_ALBUMS -> artistAlbums
        StyleEditorLibraryCollapsedSection.ARTIST_SONGS -> artistSongs
    }

internal fun StyleCollapsedDefaults.withCollapsed(
    section: StyleEditorLibraryCollapsedSection,
    collapsed: Boolean,
): StyleCollapsedDefaults = when (section) {
    StyleEditorLibraryCollapsedSection.ARTIST_ALBUMS -> copy(artistAlbums = collapsed)
    StyleEditorLibraryCollapsedSection.ARTIST_SONGS -> copy(artistSongs = collapsed)
}

/** Spacing values show as whole dp or one decimal, e.g. `8 dp` or `8.5 dp`. */
internal fun formatLibrarySpacing(value: Float): String {
    val rounded = round(value * 10f) / 10f
    return if (rounded == rounded.toInt().toFloat()) {
        "${rounded.toInt()} dp"
    } else {
        "$rounded dp"
    }
}

@get:StringRes
internal val LibraryList.labelRes: Int
    get() = when (this) {
        LibraryList.ALBUMS -> R.string.style_editor_library_list_albums
        LibraryList.ARTISTS -> R.string.style_editor_library_list_artists
        LibraryList.GENRES -> R.string.style_editor_library_list_genres
        LibraryList.PLAYLISTS -> R.string.style_editor_library_list_playlists
        LibraryList.SONGS -> R.string.style_editor_library_list_songs
        LibraryList.ALBUM_TRACKS -> R.string.style_editor_library_list_album_tracks
        LibraryList.ARTIST_ALBUMS -> R.string.style_editor_library_list_artist_albums
        LibraryList.ARTIST_SONGS -> R.string.style_editor_library_list_artist_songs
        LibraryList.GENRE_SONGS -> R.string.style_editor_library_list_genre_songs
        LibraryList.PLAYLIST_TRACKS -> R.string.style_editor_library_list_playlist_tracks
    }

@get:StringRes
internal val StyleEditorLibraryOrientation.labelRes: Int
    get() = when (this) {
        StyleEditorLibraryOrientation.PORTRAIT -> R.string.style_editor_library_portrait
        StyleEditorLibraryOrientation.LANDSCAPE -> R.string.style_editor_library_landscape
    }

@get:StringRes
internal val HeaderThumbnailStyle.labelRes: Int
    get() = when (this) {
        HeaderThumbnailStyle.SQUARE -> R.string.style_editor_library_header_square
        HeaderThumbnailStyle.ROUNDED -> R.string.style_editor_library_header_rounded
        HeaderThumbnailStyle.CIRCLE -> R.string.style_editor_library_header_circle
        HeaderThumbnailStyle.HIDDEN -> R.string.style_editor_library_header_hidden
    }

@get:StringRes
internal val RowInfoField.labelRes: Int
    get() = when (this) {
        RowInfoField.CODEC -> R.string.style_editor_library_row_info_codec
        RowInfoField.BITRATE -> R.string.style_editor_library_row_info_bitrate
        RowInfoField.SAMPLE_RATE -> R.string.style_editor_library_row_info_sample_rate
        RowInfoField.FILE_FORMAT -> R.string.style_editor_library_row_info_file_format
        RowInfoField.YEAR -> R.string.style_editor_library_row_info_year
        RowInfoField.GENRE -> R.string.style_editor_library_row_info_genre
        RowInfoField.PLAY_COUNT -> R.string.style_editor_library_row_info_play_count
        RowInfoField.LAST_PLAYED -> R.string.style_editor_library_row_info_last_played
    }
