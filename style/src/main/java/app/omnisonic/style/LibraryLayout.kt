package app.omnisonic.style

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.HeaderThumbnailStyle
import app.omnisonic.core.model.style.RowInfoField
import app.omnisonic.core.model.style.StyleListLayout
import app.omnisonic.core.model.style.StylePages

/**
 * The ten list surfaces `pages` carries (`docs/omnisonic/style/style-schema.md`
 * §1.4). [SONGS] is forward-compatible only: the Songs screen renders a
 * `LazyColumn` and never reads a column count (D-102), so its group is resolved
 * for completeness but no stepper or screen consumes it yet.
 *
 * The five detail surfaces ([ALBUM_TRACKS], [ARTIST_ALBUMS], [ARTIST_SONGS],
 * [GENRE_SONGS], [PLAYLIST_TRACKS]) are row surfaces: their spacing drives a
 * row's top and bottom padding, or the artist strip's horizontal gap, and their
 * columns are ignored.
 */
enum class LibraryList {
    ALBUMS,
    ARTISTS,
    GENRES,
    PLAYLISTS,
    SONGS,
    ALBUM_TRACKS,
    ARTIST_ALBUMS,
    ARTIST_SONGS,
    GENRE_SONGS,
    PLAYLIST_TRACKS,
}

/**
 * One list's columns and grid spacing for one orientation, already clamped into
 * a renderable range.
 *
 * The clamp never narrows the decoder: a document is validated to
 * `columns 1..12` and `spacingDp 0..64` before it reaches this module
 * (P-02 — device evidence only may narrow those bounds), so the clamp is the
 * guard for values that bypass decoding (hand-built tokens, later editor
 * writes) and cannot change a decoded document's rendering.
 */
@Immutable
data class ResolvedListGeometry(
    val columns: Int,
    val spacing: Dp,
) {
    companion object {
        val RENDERABLE_COLUMNS: IntRange = 1..12
        val RENDERABLE_SPACING: ClosedRange<Dp> = 0.dp..64.dp
    }
}

/** The portrait/landscape pair of one list; each orientation resolves alone. */
@Immutable
data class ResolvedListLayout(
    val portrait: ResolvedListGeometry,
    val landscape: ResolvedListGeometry,
) {
    fun geometryFor(isLandscape: Boolean): ResolvedListGeometry =
        if (isLandscape) landscape else portrait
}

/** The resolved header-art shape for each detail header. */
@Immutable
data class ResolvedHeaderThumbnails(
    val album: HeaderThumbnailStyle = HeaderThumbnailStyle.ROUNDED,
    val artist: HeaderThumbnailStyle = HeaderThumbnailStyle.ROUNDED,
    val genre: HeaderThumbnailStyle = HeaderThumbnailStyle.ROUNDED,
    val playlist: HeaderThumbnailStyle = HeaderThumbnailStyle.ROUNDED,
)

/** The resolved default open/closed state of the artist page sections. */
@Immutable
data class ResolvedCollapsedDefaults(
    val artistAlbums: Boolean = false,
    val artistSongs: Boolean = false,
)

/** The resolved Library list chrome options. */
@Immutable
data class ResolvedLibraryChrome(
    val showItemCount: Boolean = true,
)

/** The resolved per-row song metadata fields, in display order. */
@Immutable
data class ResolvedRowMetadata(
    val songInfo: List<RowInfoField> = emptyList(),
)

/**
 * Every list's resolved group plus the resolved Library presentation options.
 * A screen reads exactly one geometry group per surface — the list and its
 * loading placeholder share it (`style-layout.md` §Library) — and never a
 * `StyleDocument` or the raw `pages` values (GR-2).
 */
@Immutable
data class ResolvedLibraryLayout(
    val albums: ResolvedListLayout,
    val artists: ResolvedListLayout,
    val genres: ResolvedListLayout,
    val playlists: ResolvedListLayout,
    val songs: ResolvedListLayout,
    val albumTracks: ResolvedListLayout,
    val artistAlbums: ResolvedListLayout,
    val artistSongs: ResolvedListLayout,
    val genreSongs: ResolvedListLayout,
    val playlistTracks: ResolvedListLayout,
    val headerThumbnails: ResolvedHeaderThumbnails = ResolvedHeaderThumbnails(),
    val collapsed: ResolvedCollapsedDefaults = ResolvedCollapsedDefaults(),
    val chrome: ResolvedLibraryChrome = ResolvedLibraryChrome(),
    val metadata: ResolvedRowMetadata = ResolvedRowMetadata(),
) {
    fun layoutFor(list: LibraryList): ResolvedListLayout = when (list) {
        LibraryList.ALBUMS -> albums
        LibraryList.ARTISTS -> artists
        LibraryList.GENRES -> genres
        LibraryList.PLAYLISTS -> playlists
        LibraryList.SONGS -> songs
        LibraryList.ALBUM_TRACKS -> albumTracks
        LibraryList.ARTIST_ALBUMS -> artistAlbums
        LibraryList.ARTIST_SONGS -> artistSongs
        LibraryList.GENRE_SONGS -> genreSongs
        LibraryList.PLAYLIST_TRACKS -> playlistTracks
    }

    fun geometryFor(list: LibraryList, isLandscape: Boolean): ResolvedListGeometry =
        layoutFor(list).geometryFor(isLandscape)
}

/**
 * Total resolution of the document's per-list geometry: the input is a decoded
 * (hence range-validated) [StylePages], so this function adds no policy beyond
 * the renderable clamp. The Library hub reads [ResolvedLibraryLayout.albums]
 * (D-121); that coupling is deliberate.
 */
fun resolveLibraryLayout(pages: StylePages): ResolvedLibraryLayout = ResolvedLibraryLayout(
    albums = pages.albums.toResolved(),
    artists = pages.artists.toResolved(),
    genres = pages.genres.toResolved(),
    playlists = pages.playlists.toResolved(),
    songs = pages.songs.toResolved(),
    albumTracks = pages.albumTracks.toResolved(),
    artistAlbums = pages.artistAlbums.toResolved(),
    artistSongs = pages.artistSongs.toResolved(),
    genreSongs = pages.genreSongs.toResolved(),
    playlistTracks = pages.playlistTracks.toResolved(),
    headerThumbnails = ResolvedHeaderThumbnails(
        album = pages.headerThumbnails.album,
        artist = pages.headerThumbnails.artist,
        genre = pages.headerThumbnails.genre,
        playlist = pages.headerThumbnails.playlist,
    ),
    collapsed = ResolvedCollapsedDefaults(
        artistAlbums = pages.collapsed.artistAlbums,
        artistSongs = pages.collapsed.artistSongs,
    ),
    chrome = ResolvedLibraryChrome(showItemCount = pages.chrome.showItemCount),
    metadata = ResolvedRowMetadata(songInfo = pages.metadata.songInfo),
)

/**
 * The stored column count of one list in one orientation, exactly as the
 * document carries it (the editor projects this, not a resolved clamp).
 */
fun StylePages.columnsFor(list: LibraryList, isLandscape: Boolean): Int {
    val columns = layoutOf(list).columns
    return if (isLandscape) columns.landscape else columns.portrait
}

/**
 * The stored spacing of one list in one orientation, exactly as the document
 * carries it (the editor projects this, not a resolved clamp).
 */
fun StylePages.spacingFor(list: LibraryList, isLandscape: Boolean): Float {
    val spacing = layoutOf(list).spacingDp
    return if (isLandscape) spacing.landscape else spacing.portrait
}

/**
 * One-column step for one list in one orientation, clamped into
 * [ResolvedListGeometry.RENDERABLE_COLUMNS]. Every other list and the spacing
 * pair are untouched, so a stepper touches only its own entry (D-110). A step
 * other than `-1`/`+1`, or one the clamp leaves unchanged, returns this same
 * value, so the caller reports "nothing changed" instead of committing a no-op.
 */
fun StylePages.withColumnStep(list: LibraryList, isLandscape: Boolean, offset: Int): StylePages {
    if (offset != -1 && offset != 1) return this
    val layout = layoutOf(list)
    val current = if (isLandscape) layout.columns.landscape else layout.columns.portrait
    val next = (current + offset).coerceIn(ResolvedListGeometry.RENDERABLE_COLUMNS)
    if (next == current) return this
    val columns = if (isLandscape) {
        layout.columns.copy(landscape = next)
    } else {
        layout.columns.copy(portrait = next)
    }
    return withLayout(list, layout.copy(columns = columns))
}

/**
 * One-dp spacing step for one list in one orientation, clamped into
 * [ResolvedListGeometry.RENDERABLE_SPACING]. Every other list and the column
 * pair are untouched. A step other than `-1`/`+1`, or one the clamp leaves
 * unchanged, returns this same value, so the caller reports "nothing changed"
 * instead of committing a no-op.
 */
fun StylePages.withSpacingStep(list: LibraryList, isLandscape: Boolean, offset: Float): StylePages {
    if (offset != -1f && offset != 1f) return this
    val layout = layoutOf(list)
    val current = if (isLandscape) layout.spacingDp.landscape else layout.spacingDp.portrait
    val bounds = ResolvedListGeometry.RENDERABLE_SPACING
    val next = (current + offset).coerceIn(bounds.start.value, bounds.endInclusive.value)
    if (next == current) return this
    val spacing = if (isLandscape) {
        layout.spacingDp.copy(landscape = next)
    } else {
        layout.spacingDp.copy(portrait = next)
    }
    return withLayout(list, layout.copy(spacingDp = spacing))
}

private fun StylePages.layoutOf(list: LibraryList): StyleListLayout = when (list) {
    LibraryList.ALBUMS -> albums
    LibraryList.ARTISTS -> artists
    LibraryList.GENRES -> genres
    LibraryList.PLAYLISTS -> playlists
    LibraryList.SONGS -> songs
    LibraryList.ALBUM_TRACKS -> albumTracks
    LibraryList.ARTIST_ALBUMS -> artistAlbums
    LibraryList.ARTIST_SONGS -> artistSongs
    LibraryList.GENRE_SONGS -> genreSongs
    LibraryList.PLAYLIST_TRACKS -> playlistTracks
}

private fun StylePages.withLayout(list: LibraryList, layout: StyleListLayout): StylePages =
    when (list) {
        LibraryList.ALBUMS -> copy(albums = layout)
        LibraryList.ARTISTS -> copy(artists = layout)
        LibraryList.GENRES -> copy(genres = layout)
        LibraryList.PLAYLISTS -> copy(playlists = layout)
        LibraryList.SONGS -> copy(songs = layout)
        LibraryList.ALBUM_TRACKS -> copy(albumTracks = layout)
        LibraryList.ARTIST_ALBUMS -> copy(artistAlbums = layout)
        LibraryList.ARTIST_SONGS -> copy(artistSongs = layout)
        LibraryList.GENRE_SONGS -> copy(genreSongs = layout)
        LibraryList.PLAYLIST_TRACKS -> copy(playlistTracks = layout)
    }

private fun StyleListLayout.toResolved(): ResolvedListLayout = ResolvedListLayout(
    portrait = geometry(columns.portrait, spacingDp.portrait),
    landscape = geometry(columns.landscape, spacingDp.landscape),
)

private fun geometry(columns: Int, spacingDp: Float): ResolvedListGeometry = ResolvedListGeometry(
    columns = columns.coerceIn(ResolvedListGeometry.RENDERABLE_COLUMNS),
    spacing = spacingDp.dp.coerceIn(ResolvedListGeometry.RENDERABLE_SPACING),
)
