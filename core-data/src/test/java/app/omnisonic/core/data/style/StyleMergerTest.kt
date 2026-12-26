package app.omnisonic.core.data.style

import app.omnisonic.core.model.style.CornerRoundness
import app.omnisonic.core.model.style.DarkMode
import app.omnisonic.core.model.style.HomeSection
import app.omnisonic.core.model.style.HeaderThumbnailStyle
import app.omnisonic.core.model.style.HomeSectionEntry
import app.omnisonic.core.model.style.NavTab
import app.omnisonic.core.model.style.RowInfoField
import app.omnisonic.core.model.style.NavigationType
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.StyleColorChoice
import app.omnisonic.core.model.style.StyleCollapsedDefaults
import app.omnisonic.core.model.style.StyleColorRole
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleHeaderThumbnails
import app.omnisonic.core.model.style.StyleLibraryChrome
import app.omnisonic.core.model.style.StyleRowMetadata
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleEffects
import app.omnisonic.core.model.style.StyleHome
import app.omnisonic.core.model.style.StyleListLayout
import app.omnisonic.core.model.style.StyleFloatingBar
import app.omnisonic.core.model.style.StyleNavigation
import app.omnisonic.core.model.style.StylePages
import app.omnisonic.core.model.style.StyleSettingsShortcut
import app.omnisonic.core.model.style.StyleTabEntry
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class StyleMergerTest {

    private val base = StyleDocument(
        id = "base",
        name = "Base",
        app = StyleApp(
            darkMode = DarkMode.DARK,
            cornerScale = CornerRoundness.LARGE,
            effects = StyleEffects(overlayAlpha = 0.6f),
        ),
        home = StyleHome(
            sections = listOf(
                HomeSectionEntry(HomeSection.FAVORITES, visible = false),
                HomeSectionEntry(HomeSection.MOST_PLAYED),
            ),
        ),
        pages = StylePages(
            albums = StyleListLayout(
                columns = OrientationPair(portrait = 4, landscape = 6),
                spacingDp = OrientationPair(portrait = 12f, landscape = 16f),
            ),
            albumTracks = StyleListLayout(
                columns = OrientationPair(portrait = 2, landscape = 4),
                spacingDp = OrientationPair(portrait = 10f, landscape = 12f),
            ),
            headerThumbnails = StyleHeaderThumbnails(album = HeaderThumbnailStyle.SQUARE),
            collapsed = StyleCollapsedDefaults(artistAlbums = true),
            chrome = StyleLibraryChrome(showItemCount = false),
            metadata = StyleRowMetadata(songInfo = listOf(RowInfoField.CODEC, RowInfoField.YEAR)),
        ),
    )

    private val profile = StyleDocument(
        id = "mine",
        name = "Mine",
        app = StyleApp(
            darkMode = DarkMode.LIGHT,
            cornerScale = CornerRoundness.MEDIUM,
            effects = StyleEffects(overlayAlpha = 0.2f),
        ),
        home = StyleHome(sections = listOf(HomeSectionEntry(HomeSection.RECENTLY_ADDED))),
        pages = StylePages(
            albums = StyleListLayout(
                columns = OrientationPair(portrait = 7, landscape = 9),
                spacingDp = OrientationPair(portrait = 4f, landscape = 4f),
            ),
            albumTracks = StyleListLayout(
                columns = OrientationPair(portrait = 5, landscape = 7),
                spacingDp = OrientationPair(portrait = 20f, landscape = 22f),
            ),
            headerThumbnails = StyleHeaderThumbnails(album = HeaderThumbnailStyle.CIRCLE),
            collapsed = StyleCollapsedDefaults(artistAlbums = false, artistSongs = true),
            chrome = StyleLibraryChrome(showItemCount = true),
            metadata = StyleRowMetadata(songInfo = listOf(RowInfoField.BITRATE)),
        ),
        navigation = StyleNavigation(
            tabs = listOf(
                StyleTabEntry(NavTab.LIBRARY),
                StyleTabEntry(NavTab.HOME),
                StyleTabEntry(NavTab.SEARCH, visible = false),
                StyleTabEntry(NavTab.SETTINGS, visible = false),
            ),
            type = OrientationPair(
                portrait = NavigationType.BOTTOM_BAR,
                landscape = NavigationType.BOTTOM_BAR,
            ),
            inverted = true,
            transparency = 0.25f,
            floatingBar = StyleFloatingBar(
                enabled = true,
                fullWidth = true,
                horizontalPaddingDp = 20f,
            ),
            settingsShortcut = StyleSettingsShortcut(home = true),
        ),
    )

    private fun merged(result: StyleMergeResult): StyleDocument =
        (result as StyleMergeResult.Merged).document

    private fun reset(result: StyleResetResult): StyleDocument =
        (result as StyleResetResult.Reset).document

    @Test
    fun `a profile wins over the base at every depth`() {
        val document = merged(
            StyleMerger.merge(
                base,
                """{"app":{"cornerScale":"MEDIUM","effects":{"overlayAlpha":0.2}}}""",
            ),
        )

        assertThat(document.app.cornerScale).isEqualTo(CornerRoundness.MEDIUM)
        assertThat(document.app.effects.overlayAlpha).isEqualTo(0.2f)
        assertThat(document.app.darkMode).isEqualTo(DarkMode.DARK)
    }

    @Test
    fun `an absent key keeps the base value underneath`() {
        val document = merged(
            StyleMerger.merge(base, """{"pages":{"albums":{"columns":{"portrait":2}}}}"""),
        )

        assertThat(document.pages.albums.columns).isEqualTo(OrientationPair(portrait = 2, landscape = 6))
        assertThat(document.pages.albums.spacingDp).isEqualTo(base.pages.albums.spacingDp)
        assertThat(document.app.darkMode).isEqualTo(DarkMode.DARK)
    }

    @Test
    fun `a list section is replaced rather than element-merged`() {
        val document = merged(
            StyleMerger.merge(
                base,
                """{"home":{"sections":[{"section":"RECENTLY_PLAYED","visible":true}]}}""",
            ),
        )

        assertThat(document.home.sections).containsExactly(HomeSectionEntry(HomeSection.RECENTLY_PLAYED))
    }

    @Test
    fun `an absent section leaves the base section untouched`() {
        val document = merged(StyleMerger.merge(base, """{"app":{"cornerScale":"MEDIUM"}}"""))

        assertThat(document.home).isEqualTo(base.home)
        assertThat(document.pages).isEqualTo(base.pages)
    }

    @Test
    fun `unknown keys are warned about and dropped`() {
        val result = StyleMerger.merge(base, """{"app":{"mystery":1}}""") as StyleMergeResult.Merged

        assertThat(result.warnings.map { it.path }).containsExactly("app.mystery")
        assertThat(result.document.app).isEqualTo(base.app)
    }

    @Test
    fun `a wrong type is rejected with its path`() {
        val result = StyleMerger.merge(base, """{"app":{"darkMode":7}}""")

        assertThat(result).isInstanceOf(StyleMergeResult.Rejected::class.java)
        assertThat((result as StyleMergeResult.Rejected).firstMessage)
            .isEqualTo("app.darkMode: expected string, got number")
    }

    @Test
    fun `a field reset restores the base value and keeps other overrides`() {
        val document = reset(StyleMerger.resetField(profile, base, "app.cornerScale"))

        assertThat(document.app.cornerScale).isEqualTo(CornerRoundness.LARGE)
        assertThat(document.app.darkMode).isEqualTo(DarkMode.LIGHT)
        assertThat(document.app.effects.overlayAlpha).isEqualTo(0.2f)
    }

    @Test
    fun `a field reset restores one orientation of a pair`() {
        val document = reset(StyleMerger.resetField(profile, base, "pages.albums.columns.portrait"))

        assertThat(document.pages.albums.columns).isEqualTo(OrientationPair(portrait = 4, landscape = 9))
    }

    @Test
    fun `a field reset restores a whole list section`() {
        val document = reset(StyleMerger.resetField(profile, base, "home.sections"))

        assertThat(document.home).isEqualTo(base.home)
    }

    @Test
    fun `a field reset restores each new library field and leaves the rest alone`() {
        val surface = reset(StyleMerger.resetField(profile, base, "pages.albumTracks.spacingDp.landscape"))
        assertThat(surface.pages.albumTracks.spacingDp.landscape)
            .isEqualTo(base.pages.albumTracks.spacingDp.landscape)
        assertThat(surface.pages.albumTracks.spacingDp.portrait)
            .isEqualTo(profile.pages.albumTracks.spacingDp.portrait)
        assertThat(surface.pages.albumTracks.columns).isEqualTo(profile.pages.albumTracks.columns)
        assertThat(surface.pages.headerThumbnails).isEqualTo(profile.pages.headerThumbnails)

        val header = reset(StyleMerger.resetField(profile, base, "pages.headerThumbnails.album"))
        assertThat(header.pages.headerThumbnails).isEqualTo(base.pages.headerThumbnails)
        assertThat(header.pages.collapsed).isEqualTo(profile.pages.collapsed)

        val collapsed = reset(StyleMerger.resetField(profile, base, "pages.collapsed.artistAlbums"))
        assertThat(collapsed.pages.collapsed.artistAlbums)
            .isEqualTo(base.pages.collapsed.artistAlbums)
        assertThat(collapsed.pages.collapsed.artistSongs)
            .isEqualTo(profile.pages.collapsed.artistSongs)
        assertThat(collapsed.pages.chrome).isEqualTo(profile.pages.chrome)

        val chrome = reset(StyleMerger.resetField(profile, base, "pages.chrome.showItemCount"))
        assertThat(chrome.pages.chrome).isEqualTo(base.pages.chrome)
        assertThat(chrome.pages.metadata).isEqualTo(profile.pages.metadata)

        val metadata = reset(StyleMerger.resetField(profile, base, "pages.metadata.songInfo"))
        assertThat(metadata.pages.metadata).isEqualTo(base.pages.metadata)
        assertThat(metadata.pages.albumTracks).isEqualTo(profile.pages.albumTracks)
    }

    @Test
    fun `a field reset restores a null base leaf and a null base object`() {
        val profile = base.copy(
            nowPlaying = base.nowPlaying.copy(
                compact = base.nowPlaying.compact.copy(
                    thumbnail = base.nowPlaying.compact.thumbnail.copy(cornerPercent = 25f),
                    buttonColor = StyleColorChoice(StyleColorRole.PRIMARY),
                ),
            ),
        )

        val leaf = reset(StyleMerger.resetField(profile, base, "nowPlaying.compact.thumbnail.cornerPercent"))
        assertThat(leaf.nowPlaying.compact.thumbnail.cornerPercent).isNull()
        assertThat(leaf.nowPlaying.compact.buttonColor).isEqualTo(StyleColorChoice(StyleColorRole.PRIMARY))

        val whole = reset(StyleMerger.resetField(profile, base, "nowPlaying.compact.buttonColor"))
        assertThat(whole.nowPlaying.compact.buttonColor).isNull()
    }

    @Test
    fun `a field reset refuses an unknown path and the envelope`() {
        assertThat(StyleMerger.resetField(profile, base, "app.missing"))
            .isEqualTo(StyleResetResult.UnknownPath("app.missing"))
        assertThat(StyleMerger.resetField(profile, base, "id"))
            .isEqualTo(StyleResetResult.UnknownPath("id"))
    }

    @Test
    fun `a section reset restores only that section`() {
        val document = StyleMerger.resetSection(profile, base, StyleSection.PAGES)

        assertThat(document.pages).isEqualTo(base.pages)
        assertThat(document.app).isEqualTo(profile.app)
        assertThat(document.home).isEqualTo(profile.home)
        assertThat(document.navigation).isEqualTo(profile.navigation)
    }

    @Test
    fun `a navigation section reset restores only navigation`() {
        val document = StyleMerger.resetSection(profile, base, StyleSection.NAVIGATION)

        assertThat(document.navigation).isEqualTo(base.navigation)
        assertThat(document.app).isEqualTo(profile.app)
        assertThat(document.home).isEqualTo(profile.home)
        assertThat(document.pages).isEqualTo(profile.pages)
        assertThat(document.nowPlaying).isEqualTo(profile.nowPlaying)
    }

    @Test
    fun `a field reset restores navigation entries`() {
        val document = reset(StyleMerger.resetField(profile, base, "navigation.floatingBar.enabled"))

        assertThat(document.navigation.floatingBar.enabled).isEqualTo(base.navigation.floatingBar.enabled)
        assertThat(document.navigation.floatingBar.fullWidth).isEqualTo(profile.navigation.floatingBar.fullWidth)
        assertThat(document.navigation.inverted).isTrue()
    }

    @Test
    fun `reset all restores the base content and keeps the profile identity`() {
        val document = StyleMerger.resetAll(profile, base)

        assertThat(document.app).isEqualTo(base.app)
        assertThat(document.home).isEqualTo(base.home)
        assertThat(document.pages).isEqualTo(base.pages)
        assertThat(document.nowPlaying).isEqualTo(base.nowPlaying)
        assertThat(document.navigation).isEqualTo(base.navigation)
        assertThat(document.id).isEqualTo("mine")
        assertThat(document.name).isEqualTo("Mine")
    }
}
