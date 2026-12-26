package app.omnisonic.core.model.style

/**
 * Per-library presentation. Every list carries its own portrait/landscape
 * column and spacing pair so one orientation can change without touching the
 * other (D-64).
 */
data class StylePages(
    val albums: StyleListLayout = StyleListLayout(),
    val artists: StyleListLayout = StyleListLayout(),
    val genres: StyleListLayout = StyleListLayout(),
    val songs: StyleListLayout = StyleListLayout(),
    val playlists: StyleListLayout = StyleListLayout(),
    val albumTracks: StyleListLayout = StyleListLayout(),
    val artistAlbums: StyleListLayout = StyleListLayout(),
    val artistSongs: StyleListLayout = StyleListLayout(),
    val genreSongs: StyleListLayout = StyleListLayout(),
    val playlistTracks: StyleListLayout = StyleListLayout(),
    val headerThumbnails: StyleHeaderThumbnails = StyleHeaderThumbnails(),
    val collapsed: StyleCollapsedDefaults = StyleCollapsedDefaults(),
    val chrome: StyleLibraryChrome = StyleLibraryChrome(),
    val metadata: StyleRowMetadata = StyleRowMetadata(),
)

data class StyleHeaderThumbnails(
    val album: HeaderThumbnailStyle = HeaderThumbnailStyle.ROUNDED,
    val artist: HeaderThumbnailStyle = HeaderThumbnailStyle.ROUNDED,
    val genre: HeaderThumbnailStyle = HeaderThumbnailStyle.ROUNDED,
    val playlist: HeaderThumbnailStyle = HeaderThumbnailStyle.ROUNDED,
)

enum class HeaderThumbnailStyle { SQUARE, ROUNDED, CIRCLE, HIDDEN }

data class StyleCollapsedDefaults(
    val artistAlbums: Boolean = false,
    val artistSongs: Boolean = false,
)

data class StyleLibraryChrome(
    val showItemCount: Boolean = true,
)

data class StyleRowMetadata(
    val songInfo: List<RowInfoField> = emptyList(),
)

enum class RowInfoField {
    CODEC,
    BITRATE,
    SAMPLE_RATE,
    FILE_FORMAT,
    YEAR,
    GENRE,
    PLAY_COUNT,
    LAST_PLAYED,
}

data class StyleListLayout(
    val columns: OrientationPair<Int> = DEFAULT_COLUMNS,
    val spacingDp: OrientationPair<Float> = DEFAULT_SPACING,
) {
    companion object {
        val DEFAULT_COLUMNS: OrientationPair<Int> = OrientationPair(portrait = 3, landscape = 5)
        val DEFAULT_SPACING: OrientationPair<Float> = OrientationPair(portrait = 8f, landscape = 8f)
    }
}
