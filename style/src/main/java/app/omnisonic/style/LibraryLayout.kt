package app.omnisonic.style

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.StyleListLayout
import app.omnisonic.core.model.style.StylePages

/**
 * The five list surfaces `pages` carries (`docs/omnisonic/style/style-schema.md`
 * §1.4). [SONGS] is forward-compatible only: the Songs screen renders a
 * `LazyColumn` and never reads a column count (D-102), so its group is resolved
 * for completeness but no stepper or screen consumes it yet.
 */
enum class LibraryList { ALBUMS, ARTISTS, GENRES, PLAYLISTS, SONGS }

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

/**
 * Every list's resolved group. A screen reads exactly one group per surface —
 * the list and its loading placeholder share it (`style-layout.md` §Library) —
 * and never a `StyleDocument` or the raw `pages` values (GR-2).
 */
@Immutable
data class ResolvedLibraryLayout(
    val albums: ResolvedListLayout,
    val artists: ResolvedListLayout,
    val genres: ResolvedListLayout,
    val playlists: ResolvedListLayout,
    val songs: ResolvedListLayout,
) {
    fun layoutFor(list: LibraryList): ResolvedListLayout = when (list) {
        LibraryList.ALBUMS -> albums
        LibraryList.ARTISTS -> artists
        LibraryList.GENRES -> genres
        LibraryList.PLAYLISTS -> playlists
        LibraryList.SONGS -> songs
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

private fun StylePages.layoutOf(list: LibraryList): StyleListLayout = when (list) {
    LibraryList.ALBUMS -> albums
    LibraryList.ARTISTS -> artists
    LibraryList.GENRES -> genres
    LibraryList.PLAYLISTS -> playlists
    LibraryList.SONGS -> songs
}

private fun StylePages.withLayout(list: LibraryList, layout: StyleListLayout): StylePages =
    when (list) {
        LibraryList.ALBUMS -> copy(albums = layout)
        LibraryList.ARTISTS -> copy(artists = layout)
        LibraryList.GENRES -> copy(genres = layout)
        LibraryList.PLAYLISTS -> copy(playlists = layout)
        LibraryList.SONGS -> copy(songs = layout)
    }

private fun StyleListLayout.toResolved(): ResolvedListLayout = ResolvedListLayout(
    portrait = geometry(columns.portrait, spacingDp.portrait),
    landscape = geometry(columns.landscape, spacingDp.landscape),
)

private fun geometry(columns: Int, spacingDp: Float): ResolvedListGeometry = ResolvedListGeometry(
    columns = columns.coerceIn(ResolvedListGeometry.RENDERABLE_COLUMNS),
    spacing = spacingDp.dp.coerceIn(ResolvedListGeometry.RENDERABLE_SPACING),
)
