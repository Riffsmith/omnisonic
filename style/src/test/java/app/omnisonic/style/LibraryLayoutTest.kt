package app.omnisonic.style

import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.HeaderThumbnailStyle
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.RowInfoField
import app.omnisonic.core.model.style.StyleCollapsedDefaults
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleHeaderThumbnails
import app.omnisonic.core.model.style.StyleLibraryChrome
import app.omnisonic.core.model.style.StyleListLayout
import app.omnisonic.core.model.style.StylePages
import app.omnisonic.core.model.style.StyleRowMetadata
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * TODO 7b: the resolved per-list library geometry (`style-layout.md` §Library,
 * D-121). Every list carries its own portrait/landscape group, each orientation
 * resolves alone, and the clamp only guards values that bypass decoding.
 */
class LibraryLayoutTest {

    private fun list(
        portrait: Int,
        landscape: Int,
        portraitSpacing: Float = 8f,
        landscapeSpacing: Float = 8f,
    ): StyleListLayout = StyleListLayout(
        columns = OrientationPair(portrait = portrait, landscape = landscape),
        spacingDp = OrientationPair(portrait = portraitSpacing, landscape = landscapeSpacing),
    )

    @Test
    fun theDefaultDocumentResolvesTheSharedDefaultsForEveryList() {
        val library = resolveLibraryLayout(StylePages())

        assertThat(library).isEqualTo(DefaultStyleTokens.library)
        for (list in LibraryList.entries) {
            assertThat(library.geometryFor(list, isLandscape = false))
                .isEqualTo(ResolvedListGeometry(columns = 3, spacing = 8.dp))
            assertThat(library.geometryFor(list, isLandscape = true))
                .isEqualTo(ResolvedListGeometry(columns = 5, spacing = 8.dp))
        }
    }

    @Test
    fun portraitAndLandscapeResolveIndependentlyForEveryWiredList() {
        val library = resolveLibraryLayout(
            StylePages(
                albums = list(2, 6, 4f, 16f),
                artists = list(3, 7, 6f, 18f),
                genres = list(4, 8, 8f, 20f),
                playlists = list(5, 9, 10f, 22f),
                songs = list(6, 10, 12f, 24f),
                albumTracks = list(7, 11, 2f, 14f),
                artistAlbums = list(8, 12, 3f, 15f),
                artistSongs = list(9, 1, 4f, 17f),
                genreSongs = list(10, 2, 5f, 19f),
                playlistTracks = list(11, 3, 6f, 21f),
            ),
        )

        val expected = mapOf(
            LibraryList.ALBUMS to (2 to 6),
            LibraryList.ARTISTS to (3 to 7),
            LibraryList.GENRES to (4 to 8),
            LibraryList.PLAYLISTS to (5 to 9),
            LibraryList.SONGS to (6 to 10),
            LibraryList.ALBUM_TRACKS to (7 to 11),
            LibraryList.ARTIST_ALBUMS to (8 to 12),
            LibraryList.ARTIST_SONGS to (9 to 1),
            LibraryList.GENRE_SONGS to (10 to 2),
            LibraryList.PLAYLIST_TRACKS to (11 to 3),
        )
        assertThat(expected.keys).containsExactlyElementsIn(LibraryList.entries)

        for ((list, columns) in expected) {
            assertThat(library.geometryFor(list, isLandscape = false).columns)
                .isEqualTo(columns.first)
            assertThat(library.geometryFor(list, isLandscape = true).columns)
                .isEqualTo(columns.second)
        }
        assertThat(library.geometryFor(LibraryList.ALBUMS, isLandscape = true).spacing)
            .isEqualTo(16.dp)
        assertThat(library.geometryFor(LibraryList.PLAYLISTS, isLandscape = true).spacing)
            .isEqualTo(22.dp)
        assertThat(library.geometryFor(LibraryList.ALBUM_TRACKS, isLandscape = false).spacing)
            .isEqualTo(2.dp)
        assertThat(library.geometryFor(LibraryList.ALBUM_TRACKS, isLandscape = true).spacing)
            .isEqualTo(14.dp)
        assertThat(library.geometryFor(LibraryList.ARTIST_SONGS, isLandscape = true).spacing)
            .isEqualTo(17.dp)
        assertThat(library.geometryFor(LibraryList.PLAYLIST_TRACKS, isLandscape = false).spacing)
            .isEqualTo(6.dp)

        // No two lists share a group, so overriding one never moves another.
        assertThat(
            LibraryList.entries.map { list -> library.layoutFor(list) }.toSet(),
        ).hasSize(LibraryList.entries.size)
    }

    @Test
    fun aListKeepsTheSharedDefaultUntilOneOrientationIsOverridden() {
        val library = resolveLibraryLayout(
            StylePages(
                albums = StyleListLayout(
                    columns = OrientationPair(
                        portrait = StyleListLayout.DEFAULT_COLUMNS.portrait,
                        landscape = 7,
                    ),
                ),
            ),
        )

        assertThat(library.albums.portrait).isEqualTo(library.artists.portrait)
        assertThat(library.albums.landscape.columns).isEqualTo(7)
        assertThat(library.albums.landscape.spacing).isEqualTo(library.albums.portrait.spacing)
        assertThat(library.artists.landscape.columns)
            .isEqualTo(StyleListLayout.DEFAULT_COLUMNS.landscape)
    }

    @Test
    fun columnValuesClampToTheRenderableRange() {
        val library = resolveLibraryLayout(
            StylePages(
                albums = list(0, 13),
                artists = list(-4, 99),
                genres = list(1, 12),
                playlists = list(2, 11),
                songs = list(0, 13),
            ),
        )

        assertThat(library.albums.portrait.columns).isEqualTo(1)
        assertThat(library.albums.landscape.columns).isEqualTo(12)
        assertThat(library.artists.portrait.columns).isEqualTo(1)
        assertThat(library.artists.landscape.columns).isEqualTo(12)
        assertThat(library.genres.portrait.columns).isEqualTo(1)
        assertThat(library.genres.landscape.columns).isEqualTo(12)
        assertThat(library.playlists.portrait.columns).isEqualTo(2)
        assertThat(library.playlists.landscape.columns).isEqualTo(11)

        assertThat(ResolvedListGeometry.RENDERABLE_COLUMNS).isEqualTo(1..12)
    }

    @Test
    fun spacingValuesClampToTheRenderableRange() {
        val library = resolveLibraryLayout(
            StylePages(albums = list(3, 5, portraitSpacing = -4f, landscapeSpacing = 200f)),
        )

        assertThat(library.albums.portrait.spacing).isEqualTo(0.dp)
        assertThat(library.albums.landscape.spacing).isEqualTo(64.dp)
        assertThat(ResolvedListGeometry.RENDERABLE_SPACING.start).isEqualTo(0.dp)
        assertThat(ResolvedListGeometry.RENDERABLE_SPACING.endInclusive).isEqualTo(64.dp)
    }

    @Test
    fun detailSurfacesResolveTheirOwnSpacingInBothOrientations() {
        val library = resolveLibraryLayout(
            StylePages(
                albumTracks = list(3, 5, 2f, 18f),
                artistAlbums = list(3, 5, 4f, 20f),
                artistSongs = list(3, 5, 6f, 22f),
                genreSongs = list(3, 5, 8f, 24f),
                playlistTracks = list(3, 5, 10f, 26f),
            ),
        )
        val expected = mapOf(
            LibraryList.ALBUM_TRACKS to (2.dp to 18.dp),
            LibraryList.ARTIST_ALBUMS to (4.dp to 20.dp),
            LibraryList.ARTIST_SONGS to (6.dp to 22.dp),
            LibraryList.GENRE_SONGS to (8.dp to 24.dp),
            LibraryList.PLAYLIST_TRACKS to (10.dp to 26.dp),
        )

        for ((list, spacing) in expected) {
            assertThat(library.geometryFor(list, isLandscape = false).spacing)
                .isEqualTo(spacing.first)
            assertThat(library.geometryFor(list, isLandscape = true).spacing)
                .isEqualTo(spacing.second)
        }
    }

    @Test
    fun spacingForReturnsTheStoredValueAndSpacingStepTouchesOneSurfaceOnly() {
        val pages = StylePages(
            albumTracks = list(3, 5, 8.5f, 14f),
            artistAlbums = list(3, 5, 12f, 16f),
        )

        assertThat(pages.spacingFor(LibraryList.ALBUM_TRACKS, isLandscape = false)).isEqualTo(8.5f)
        assertThat(pages.spacingFor(LibraryList.ALBUM_TRACKS, isLandscape = true)).isEqualTo(14f)

        val stepped = pages.withSpacingStep(LibraryList.ALBUM_TRACKS, isLandscape = false, offset = 1f)

        assertThat(stepped.spacingFor(LibraryList.ALBUM_TRACKS, isLandscape = false)).isEqualTo(9.5f)
        assertThat(stepped.spacingFor(LibraryList.ALBUM_TRACKS, isLandscape = true)).isEqualTo(14f)
        assertThat(stepped.albumTracks.columns).isEqualTo(pages.albumTracks.columns)
        assertThat(stepped.artistAlbums).isEqualTo(pages.artistAlbums)
        assertThat(stepped.albums).isEqualTo(pages.albums)
    }

    @Test
    fun spacingStepClampsToTheRenderableBoundsAndRefusesNonUnitSteps() {
        val pages = StylePages(
            playlistTracks = list(
                3,
                5,
                ResolvedListGeometry.RENDERABLE_SPACING.start.value,
                ResolvedListGeometry.RENDERABLE_SPACING.endInclusive.value,
            ),
        )

        assertThat(pages.withSpacingStep(LibraryList.PLAYLIST_TRACKS, isLandscape = false, offset = -1f))
            .isSameInstanceAs(pages)
        assertThat(pages.withSpacingStep(LibraryList.PLAYLIST_TRACKS, isLandscape = true, offset = 1f))
            .isSameInstanceAs(pages)
        assertThat(pages.withSpacingStep(LibraryList.PLAYLIST_TRACKS, isLandscape = false, offset = 0f))
            .isSameInstanceAs(pages)
        assertThat(pages.withSpacingStep(LibraryList.PLAYLIST_TRACKS, isLandscape = false, offset = 2f))
            .isSameInstanceAs(pages)
        assertThat(
            pages.withSpacingStep(LibraryList.PLAYLIST_TRACKS, isLandscape = true, offset = -1f)
                .spacingFor(LibraryList.PLAYLIST_TRACKS, isLandscape = true),
        ).isEqualTo(ResolvedListGeometry.RENDERABLE_SPACING.endInclusive.value - 1f)
    }

    @Test
    fun spacingValuesClampForEveryNewSurface() {
        val library = resolveLibraryLayout(
            StylePages(
                albumTracks = list(3, 5, -4f, 200f),
                artistAlbums = list(3, 5, -4f, 200f),
                artistSongs = list(3, 5, -4f, 200f),
                genreSongs = list(3, 5, -4f, 200f),
                playlistTracks = list(3, 5, -4f, 200f),
            ),
        )

        for (list in listOf(
            LibraryList.ALBUM_TRACKS,
            LibraryList.ARTIST_ALBUMS,
            LibraryList.ARTIST_SONGS,
            LibraryList.GENRE_SONGS,
            LibraryList.PLAYLIST_TRACKS,
        )) {
            assertThat(library.geometryFor(list, isLandscape = false).spacing).isEqualTo(0.dp)
            assertThat(library.geometryFor(list, isLandscape = true).spacing).isEqualTo(64.dp)
        }
    }

    @Test
    fun gridSpacingFollowsTheSameOrientationPairAsColumns() {
        val library = resolveLibraryLayout(StylePages(genres = list(2, 9, 6f, 30f)))

        assertThat(library.genres.portrait).isEqualTo(ResolvedListGeometry(2, 6.dp))
        assertThat(library.genres.landscape).isEqualTo(ResolvedListGeometry(9, 30.dp))
        assertThat(library.genres.portrait.spacing).isNotEqualTo(library.genres.landscape.spacing)
    }

    @Test
    fun songsResolvesItsOwnForwardCompatibleGroup() {
        val library = resolveLibraryLayout(
            StylePages(albums = list(2, 4), songs = list(6, 10, 12f, 14f)),
        )

        assertThat(library.songs).isNotEqualTo(library.albums)
        assertThat(library.geometryFor(LibraryList.SONGS, isLandscape = false))
            .isEqualTo(ResolvedListGeometry(6, 12.dp))
        assertThat(library.geometryFor(LibraryList.ALBUMS, isLandscape = false))
            .isEqualTo(ResolvedListGeometry(2, 8.dp))
    }

    @Test
    fun aColumnStepChangesOnlyTheAddressedListAndOrientation() {
        val pages = StylePages(
            albums = list(2, 6),
            artists = list(3, 7),
        )

        val stepped = pages.withColumnStep(LibraryList.ALBUMS, isLandscape = false, offset = 1)

        assertThat(stepped.columnsFor(LibraryList.ALBUMS, isLandscape = false)).isEqualTo(3)
        assertThat(stepped.columnsFor(LibraryList.ALBUMS, isLandscape = true)).isEqualTo(6)
        assertThat(stepped.columnsFor(LibraryList.ARTISTS, isLandscape = false)).isEqualTo(3)
        assertThat(stepped.artists).isEqualTo(pages.artists)
        assertThat(stepped.albums.spacingDp).isEqualTo(pages.albums.spacingDp)
        assertThat(stepped.songs).isEqualTo(pages.songs)
    }

    @Test
    fun aColumnStepStopsAtTheRenderableBoundsAndKeepsTheValueWhenUnchanged() {
        val pages = StylePages(
            albums = list(
                ResolvedListGeometry.RENDERABLE_COLUMNS.first,
                ResolvedListGeometry.RENDERABLE_COLUMNS.last,
            ),
        )

        // At both bounds the clamp owns the value, so the step changes nothing
        // and returns the same instance for the caller to report a no-op.
        assertThat(pages.withColumnStep(LibraryList.ALBUMS, isLandscape = false, offset = -1))
            .isSameInstanceAs(pages)
        assertThat(pages.withColumnStep(LibraryList.ALBUMS, isLandscape = true, offset = 1))
            .isSameInstanceAs(pages)
        // A step that starts inside the range still applies.
        assertThat(
            pages.withColumnStep(LibraryList.ALBUMS, isLandscape = true, offset = -1)
                .columnsFor(LibraryList.ALBUMS, isLandscape = true),
        ).isEqualTo(ResolvedListGeometry.RENDERABLE_COLUMNS.last - 1)
    }

    @Test
    fun aStepOtherThanOnePositionChangesNothing() {
        val pages = StylePages(albums = list(4, 8))

        assertThat(pages.withColumnStep(LibraryList.ALBUMS, isLandscape = false, offset = 0))
            .isSameInstanceAs(pages)
        assertThat(pages.withColumnStep(LibraryList.ALBUMS, isLandscape = false, offset = 3))
            .isSameInstanceAs(pages)
    }

    @Test
    fun theResolverPublishesPerListGroupsAndNoGlobalGridPair() {
        val document = StyleDocument(id = "library-groups", name = "Library Groups").copy(
            pages = StylePages(artists = list(1, 11, 2f, 40f)),
        )
        val tokens = StyleTokenResolver.resolve(document)

        assertThat(tokens.library.artists.portrait).isEqualTo(ResolvedListGeometry(1, 2.dp))
        assertThat(tokens.library.artists.landscape).isEqualTo(ResolvedListGeometry(11, 40.dp))
        assertThat(tokens.library.albums).isEqualTo(DefaultStyleTokens.library.albums)
        assertThat(tokens.library).isEqualTo(resolveLibraryLayout(document.pages))
        // The generic layout group carries no geometry, so no second source can drift.
        assertThat(tokens.layout).isEqualTo(DefaultStyleTokens.layout)
    }

    @Test
    fun presentationOptionsDefaultToTodaysLookAndResolveFromPages() {
        val defaults = resolveLibraryLayout(StylePages())

        for (header in listOf(
            defaults.headerThumbnails.album,
            defaults.headerThumbnails.artist,
            defaults.headerThumbnails.genre,
            defaults.headerThumbnails.playlist,
        )) {
            assertThat(header).isEqualTo(HeaderThumbnailStyle.ROUNDED)
        }
        assertThat(defaults.collapsed.artistAlbums).isFalse()
        assertThat(defaults.collapsed.artistSongs).isFalse()
        assertThat(defaults.chrome.showItemCount).isTrue()
        assertThat(defaults.metadata.songInfo).isEmpty()
        assertThat(defaults).isEqualTo(DefaultStyleTokens.library)

        val pages = StylePages(
            headerThumbnails = StyleHeaderThumbnails(
                album = HeaderThumbnailStyle.SQUARE,
                artist = HeaderThumbnailStyle.CIRCLE,
                genre = HeaderThumbnailStyle.HIDDEN,
                playlist = HeaderThumbnailStyle.SQUARE,
            ),
            collapsed = StyleCollapsedDefaults(artistAlbums = true, artistSongs = false),
            chrome = StyleLibraryChrome(showItemCount = false),
            metadata = StyleRowMetadata(listOf(RowInfoField.CODEC, RowInfoField.BITRATE)),
        )
        val library = resolveLibraryLayout(pages)

        assertThat(library.headerThumbnails.album).isEqualTo(HeaderThumbnailStyle.SQUARE)
        assertThat(library.headerThumbnails.artist).isEqualTo(HeaderThumbnailStyle.CIRCLE)
        assertThat(library.headerThumbnails.genre).isEqualTo(HeaderThumbnailStyle.HIDDEN)
        assertThat(library.headerThumbnails.playlist).isEqualTo(HeaderThumbnailStyle.SQUARE)
        assertThat(library.collapsed.artistAlbums).isTrue()
        assertThat(library.collapsed.artistSongs).isFalse()
        assertThat(library.chrome.showItemCount).isFalse()
        assertThat(library.metadata.songInfo)
            .containsExactly(RowInfoField.CODEC, RowInfoField.BITRATE)
            .inOrder()

        val tokens = StyleTokenResolver.resolve(
            StyleDocument(id = "presentation", name = "Presentation").copy(pages = pages),
        )
        assertThat(tokens.library.headerThumbnails)
            .isEqualTo(library.headerThumbnails)
        assertThat(tokens.library.chrome).isEqualTo(library.chrome)
        assertThat(tokens.library.metadata).isEqualTo(library.metadata)
        assertThat(tokens.library.collapsed).isEqualTo(library.collapsed)
    }
}
