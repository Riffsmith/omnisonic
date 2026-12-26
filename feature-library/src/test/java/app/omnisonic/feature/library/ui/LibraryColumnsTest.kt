package app.omnisonic.feature.library.ui

import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.StyleListLayout
import app.omnisonic.core.model.style.StylePages
import app.omnisonic.feature.library.browse.LibrarySection
import app.omnisonic.feature.library.detail.DetailKind
import app.omnisonic.style.DefaultStyleTokens
import app.omnisonic.style.LibraryList
import app.omnisonic.style.ResolvedListGeometry
import app.omnisonic.style.resolveLibraryLayout
import app.omnisonic.style.withColumnStep
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * TODO 7b: every wired Library section resolves exactly one style group, and
 * both the list body and its loading placeholder read that same group
 * (`style-layout.md` §Library). The hub follows the Albums group (D-121) and
 * Songs never renders a grid (D-102).
 */
class LibraryColumnsTest {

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
    fun everySectionMapsToItsOwnStyleList() {
        assertThat(LibrarySection.ALBUMS.styleList()).isEqualTo(LibraryList.ALBUMS)
        assertThat(LibrarySection.ARTISTS.styleList()).isEqualTo(LibraryList.ARTISTS)
        assertThat(LibrarySection.GENRES.styleList()).isEqualTo(LibraryList.GENRES)
        assertThat(LibrarySection.PLAYLISTS.styleList()).isEqualTo(LibraryList.PLAYLISTS)
        assertThat(LibrarySection.SONGS.styleList()).isEqualTo(LibraryList.SONGS)
    }

    @Test
    fun everyDetailTrackSurfaceMapsToItsOwnStyleList() {
        assertThat(DetailKind.ALBUM.trackList()).isEqualTo(LibraryList.ALBUM_TRACKS)
        assertThat(DetailKind.ARTIST.trackList()).isEqualTo(LibraryList.ARTIST_SONGS)
        assertThat(DetailKind.GENRE.trackList()).isEqualTo(LibraryList.GENRE_SONGS)
        assertThat(DetailKind.PLAYLIST.trackList()).isEqualTo(LibraryList.PLAYLIST_TRACKS)
        assertThat(artistAlbumStripList).isEqualTo(LibraryList.ARTIST_ALBUMS)
    }

    @Test
    fun detailSurfacesResolveTheirOwnSpacingAndNotTheAlbumsGrid() {
        val library = resolveLibraryLayout(
            StylePages(
                albums = list(2, 6, 4f, 16f),
                albumTracks = list(3, 5, 6f, 18f),
                artistAlbums = list(3, 5, 8f, 20f),
                artistSongs = list(3, 5, 10f, 22f),
                genreSongs = list(3, 5, 12f, 24f),
                playlistTracks = list(3, 5, 14f, 26f),
            ),
        )

        assertThat(library.geometryFor(DetailKind.ALBUM.trackList(), isLandscape = false).spacing)
            .isEqualTo(6.dp)
        assertThat(library.geometryFor(DetailKind.ALBUM.trackList(), isLandscape = true).spacing)
            .isEqualTo(18.dp)
        assertThat(library.geometryFor(DetailKind.ARTIST.trackList(), isLandscape = false).spacing)
            .isEqualTo(10.dp)
        assertThat(library.geometryFor(artistAlbumStripList, isLandscape = true).spacing)
            .isEqualTo(20.dp)
        assertThat(library.geometryFor(DetailKind.GENRE.trackList(), isLandscape = true).spacing)
            .isEqualTo(24.dp)
        assertThat(library.geometryFor(DetailKind.PLAYLIST.trackList(), isLandscape = false).spacing)
            .isEqualTo(14.dp)
        assertThat(library.geometryFor(artistAlbumStripList, isLandscape = false).spacing)
            .isNotEqualTo(library.geometryFor(LibrarySection.ALBUMS.styleList(), isLandscape = false).spacing)
    }

    @Test
    fun eachGridSectionResolvesItsOwnGroupInBothOrientations() {
        val library = resolveLibraryLayout(
            StylePages(
                albums = list(2, 6, 4f, 16f),
                artists = list(3, 7, 6f, 18f),
                genres = list(4, 8, 8f, 20f),
                playlists = list(5, 9, 10f, 22f),
            ),
        )

        assertThat(library.geometryForSection(LibrarySection.ALBUMS, isLandscape = false))
            .isEqualTo(library.albums.portrait)
        assertThat(library.geometryForSection(LibrarySection.ALBUMS, isLandscape = true))
            .isEqualTo(library.albums.landscape)
        assertThat(library.geometryForSection(LibrarySection.ARTISTS, isLandscape = false).columns)
            .isEqualTo(3)
        assertThat(library.geometryForSection(LibrarySection.GENRES, isLandscape = true).columns)
            .isEqualTo(8)
        assertThat(library.geometryForSection(LibrarySection.PLAYLISTS, isLandscape = true))
            .isEqualTo(ResolvedListGeometry(columns = 9, spacing = 22.dp))
    }

    @Test
    fun thePlaceholderReadsTheSameGroupTheListBodyReceives() {
        val library = resolveLibraryLayout(StylePages(albums = list(2, 6)))
        val geometry = library.geometryForSection(LibrarySection.ALBUMS, isLandscape = false)

        assertThat(placeholderSlotCount(geometry)).isEqualTo(geometry.columns * 3)
        assertThat(placeholderSlotCount(geometry)).isEqualTo(6)
        assertThat(geometry).isSameInstanceAs(library.albums.portrait)
    }

    @Test
    fun songsNeverRendersAGridEvenWhenItsColumnsChange() {
        val library = resolveLibraryLayout(
            StylePages(albums = list(2, 4), songs = list(9, 12, 12f, 14f)),
        )

        assertThat(LibrarySection.SONGS.rendersGrid()).isFalse()
        for (section in LibrarySection.entries - LibrarySection.SONGS) {
            assertThat(section.rendersGrid()).isTrue()
        }
        // The songs group resolves (forward-compatible) but moves no grid surface.
        assertThat(library.songs.portrait.columns).isEqualTo(9)
        assertThat(library.geometryForSection(LibrarySection.ALBUMS, isLandscape = false))
            .isEqualTo(ResolvedListGeometry(columns = 2, spacing = 8.dp))
    }

    @Test
    fun theHubFollowsTheAlbumsGroupInBothOrientations() {
        val library = resolveLibraryLayout(
            StylePages(albums = list(2, 6, 4f, 16f), artists = list(5, 9, 10f, 12f)),
        )

        assertThat(library.geometryForSection(LibrarySection.ALBUMS, isLandscape = false))
            .isEqualTo(library.albums.portrait)
        assertThat(library.geometryForSection(LibrarySection.ALBUMS, isLandscape = true))
            .isEqualTo(library.albums.landscape)
        assertThat(library.geometryForSection(LibrarySection.ALBUMS, isLandscape = false))
            .isNotEqualTo(library.geometryForSection(LibrarySection.ARTISTS, isLandscape = false))
    }

    @Test
    fun theDefaultTokensGiveEveryLibraryListOneSharedGeometry() {
        val library = DefaultStyleTokens.library

        for (list in LibraryList.entries) {
            assertThat(library.geometryFor(list, isLandscape = false).columns).isEqualTo(3)
            assertThat(library.geometryFor(list, isLandscape = true).columns).isEqualTo(5)
            assertThat(library.geometryFor(list, isLandscape = false).spacing)
                .isEqualTo(8.dp)
        }
        assertThat(library.geometryForSection(LibrarySection.ALBUMS, isLandscape = true))
            .isEqualTo(library.artists.landscape)
    }

    @Test
    fun aColumnStepFromTheEditorChangesTheHubGroupAndNoOtherList() {
        val pages = StylePages(albums = list(2, 12), artists = list(4, 9))
        val before = resolveLibraryLayout(pages)

        // TODO 7c writes through the `:style` step, so the resolved groups the
        // Library screens and the D-121 hub read follow the same write.
        val after = resolveLibraryLayout(
            pages.withColumnStep(LibraryList.ALBUMS, isLandscape = false, offset = 1),
        )

        assertThat(after.geometryForSection(LibrarySection.ALBUMS, isLandscape = false).columns)
            .isEqualTo(before.geometryForSection(LibrarySection.ALBUMS, isLandscape = false).columns + 1)
        assertThat(after.geometryForSection(LibrarySection.ALBUMS, isLandscape = true))
            .isEqualTo(before.geometryForSection(LibrarySection.ALBUMS, isLandscape = true))
        assertThat(after.geometryForSection(LibrarySection.ARTISTS, isLandscape = false))
            .isEqualTo(before.geometryForSection(LibrarySection.ARTISTS, isLandscape = false))
        // Songs stays forward-compatible: its group moved by nothing (D-102).
        assertThat(after.songs).isEqualTo(before.songs)
    }
}
