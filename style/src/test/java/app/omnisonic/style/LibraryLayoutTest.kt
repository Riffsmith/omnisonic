package app.omnisonic.style

import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleListLayout
import app.omnisonic.core.model.style.StylePages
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
            ),
        )

        val expected = mapOf(
            LibraryList.ALBUMS to (2 to 6),
            LibraryList.ARTISTS to (3 to 7),
            LibraryList.GENRES to (4 to 8),
            LibraryList.PLAYLISTS to (5 to 9),
            LibraryList.SONGS to (6 to 10),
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

        // No two lists share a group, so overriding one never moves another.
        assertThat(
            listOf(
                library.albums,
                library.artists,
                library.genres,
                library.playlists,
                library.songs,
            ).toSet(),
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
}
