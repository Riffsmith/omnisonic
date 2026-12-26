package app.omnisonic.core.model.style

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class NavigationModelTest {

    private fun document(navigation: String? = "{}", extra: String? = null): String {
        val fields = buildList {
            add("\"schemaVersion\":4")
            add("\"id\":\"style-id\"")
            add("\"name\":\"Style name\"")
            add("\"app\":{}")
            add("\"home\":{}")
            add("\"pages\":{}")
            add("\"nowPlaying\":{}")
            navigation?.let { add("\"navigation\":$it") }
            extra?.let { add(it) }
        }
        return fields.joinToString(separator = ",", prefix = "{", postfix = "}")
    }

    private fun accepted(json: String): StyleDecodeResult.Decoded =
        when (val result = StyleDecoder.decode(json)) {
            is StyleDecodeResult.Decoded -> result
            is StyleDecodeResult.Rejected ->
                throw AssertionError("expected a decoded document, got ${result.errors.map { it.message }}")
        }

    private fun rejected(json: String): StyleDecodeResult.Rejected =
        when (val result = StyleDecoder.decode(json)) {
            is StyleDecodeResult.Rejected -> result
            is StyleDecodeResult.Decoded -> throw AssertionError("expected a rejection, got ${result.document}")
        }

    @Test
    fun `navigation defaults match the shipped shell`() {
        assertThat(StyleNavigation()).isEqualTo(
            StyleNavigation(
                tabs = listOf(
                    StyleTabEntry(NavTab.HOME),
                    StyleTabEntry(NavTab.LIBRARY),
                    StyleTabEntry(NavTab.SEARCH),
                    StyleTabEntry(NavTab.SETTINGS),
                ),
                type = OrientationPair(
                    portrait = NavigationType.BOTTOM_BAR,
                    landscape = NavigationType.NAVIGATION_RAIL,
                ),
                inverted = false,
                transparency = 0f,
                floatingBar = StyleFloatingBar(
                    enabled = false,
                    fullWidth = false,
                    horizontalPaddingDp = 16f,
                ),
                statusBar = StyleSystemBarProtection(enabled = false, transparency = 0f),
                navigationBar = StyleSystemBarProtection(enabled = false, transparency = 0f),
                settingsShortcut = StyleSettingsShortcut(home = false, library = false),
            ),
        )
    }

    @Test
    fun `missing navigation section rejects in v4`() {
        val result = rejected(document(navigation = null))

        assertThat(result.errors).hasSize(1)
        assertThat(result.firstMessage).isEqualTo("navigation: required field is missing")
    }

    @Test
    fun `navigation tokens decode by name and reject unknown values`() {
        val decoded = accepted(
            document(
                navigation = """
                    {
                      "tabs": [{"tab": "LIBRARY"}, {"tab": "SEARCH", "visible": false}],
                      "type": {"portrait": "BOTTOM_BAR", "landscape": "NAVIGATION_RAIL"},
                      "inverted": true,
                      "transparency": 0.5,
                      "floatingBar": {"enabled": true, "fullWidth": true, "horizontalPaddingDp": 24},
                      "statusBar": {"enabled": true, "transparency": 0.2},
                      "navigationBar": {"enabled": true, "transparency": 0.4},
                      "settingsShortcut": {"home": true, "library": true}
                    }
                """.trimIndent(),
            ),
        )

        assertThat(decoded.document.navigation.tabs).containsExactly(
            StyleTabEntry(NavTab.LIBRARY),
            StyleTabEntry(NavTab.SEARCH, visible = false),
        ).inOrder()
        assertThat(decoded.document.navigation.type.landscape).isEqualTo(NavigationType.NAVIGATION_RAIL)
        assertThat(decoded.document.navigation.inverted).isTrue()
        assertThat(decoded.document.navigation.transparency).isEqualTo(0.5f)
        assertThat(decoded.document.navigation.floatingBar).isEqualTo(
            StyleFloatingBar(enabled = true, fullWidth = true, horizontalPaddingDp = 24f),
        )
        assertThat(decoded.document.navigation.settingsShortcut.home).isTrue()
        assertThat(decoded.document.navigation.settingsShortcut.library).isTrue()

        val badTab = rejected(document(navigation = """{"tabs":[{"tab":"QUEUE"}]}"""))
        assertThat(badTab.firstMessage).startsWith(
            "navigation.tabs[0].tab: unknown value 'QUEUE'; expected one of HOME, LIBRARY, SEARCH, SETTINGS",
        )
        val badType = rejected(document(navigation = """{"type":{"portrait":"DRAWER","landscape":"RAIL"}}"""))
        assertThat(badType.firstMessage).startsWith(
            "navigation.type.portrait: unknown value 'DRAWER'; expected one of BOTTOM_BAR, NAVIGATION_RAIL",
        )
    }

    @Test
    fun `tab list rejects empty, oversized and duplicate entries`() {
        assertThat(rejected(document(navigation = """{"tabs":[]}""")).firstMessage)
            .isEqualTo("navigation.tabs: at least one tab is required")

        val oversized = rejected(
            document(
                navigation = """{"tabs":[
                    {"tab":"HOME"},{"tab":"LIBRARY"},{"tab":"SEARCH"},{"tab":"SETTINGS"},{"tab":"HOME"}
                ]}""",
            ),
        )
        assertThat(oversized.errors.map { it.message }).contains(
            "navigation.tabs: value 5 is out of range 1..4",
        )
        assertThat(oversized.errors.map { it.message }).contains(
            "navigation.tabs[4]: duplicate tab 'HOME'; each tab appears at most once (first at [0])",
        )

        val duplicate = rejected(
            document(navigation = """{"tabs":[{"tab":"LIBRARY"},{"tab":"LIBRARY"}]}"""),
        )
        assertThat(duplicate.firstMessage)
            .isEqualTo("navigation.tabs[1]: duplicate tab 'LIBRARY'; each tab appears at most once (first at [0])")
    }

    @Test
    fun `numeric bounds and unknown keys use the shared decoder contract`() {
        assertThat(rejected(document(navigation = """{"transparency":1.5}""")).firstMessage)
            .isEqualTo("navigation.transparency: value 1.5 is out of range 0.0..1.0")
        assertThat(rejected(document(navigation = """{"floatingBar":{"horizontalPaddingDp":33}}""")).firstMessage)
            .isEqualTo("navigation.floatingBar.horizontalPaddingDp: value 33.0 is out of range 0.0..32.0")
        assertThat(rejected(document(navigation = """{"statusBar":{"transparency":-0.1}}""")).firstMessage)
            .isEqualTo("navigation.statusBar.transparency: value -0.1 is out of range 0.0..1.0")
        assertThat(rejected(document(navigation = """{"navigationBar":{"transparency":2}}""")).firstMessage)
            .isEqualTo("navigation.navigationBar.transparency: value 2.0 is out of range 0.0..1.0")

        val decoded = accepted(document(navigation = """{"mystery":1,"statusBar":{"stray":true}}"""))
        assertThat(decoded.warnings.map { it.path }).containsExactly(
            "navigation.mystery",
            "navigation.statusBar.stray",
        ).inOrder()
        assertThat(decoded.warnings.map { it.message }).containsExactly(
            "navigation.mystery: unknown key dropped",
            "navigation.statusBar.stray: unknown key dropped",
        ).inOrder()
    }

    @Test
    fun `portrait rail and unreachable navigation states reject semantically`() {
        assertThat(
            rejected(
                document(navigation = """{"type":{"portrait":"NAVIGATION_RAIL","landscape":"NAVIGATION_RAIL"}}"""),
            ).firstMessage,
        ).isEqualTo("navigation.type.portrait: Rail is only available in landscape")

        assertThat(
            rejected(
                document(navigation = """{"tabs":[{"tab":"SEARCH"},{"tab":"SETTINGS"}]}"""),
            ).firstMessage,
        ).isEqualTo("navigation.tabs: at least one of HOME or LIBRARY must be visible")

        assertThat(
            rejected(
                document(
                    navigation = """
                        {
                          "tabs":[{"tab":"HOME"},{"tab":"SETTINGS","visible":false}],
                          "settingsShortcut":{"home":false,"library":true}
                        }
                    """.trimIndent(),
                ),
            ).firstMessage,
        ).isEqualTo(
            "navigation.tabs: Settings must stay reachable; keep the Settings tab visible or enable a " +
                "Settings shortcut on a visible Home or Library screen",
        )

        val hiddenHomeShortcut = accepted(
            document(
                navigation = """
                    {
                      "tabs":[{"tab":"HOME"},{"tab":"LIBRARY","visible":false},{"tab":"SETTINGS","visible":false}],
                      "settingsShortcut":{"home":true,"library":true}
                    }
                """.trimIndent(),
            ),
        )
        assertThat(hiddenHomeShortcut.document.navigation.settingsShortcut.home).isTrue()
    }

    @Test
    fun `semantic issues are exposed for editor pre-checks`() {
        val document = StyleDocument(
            id = "style-id",
            name = "Style name",
            navigation = StyleNavigation(
                tabs = listOf(StyleTabEntry(NavTab.HOME), StyleTabEntry(NavTab.SETTINGS, visible = false)),
            ),
        )

        assertThat(document.navigationSemanticIssues().map { it.path }).containsExactly("navigation.tabs")
        assertThat(document.copy(navigation = StyleNavigation()).navigationSemanticIssues()).isEmpty()
    }

    @Test
    fun `writer emits navigation after nowPlaying in canonical order`() {
        val document = StyleDocument(
            id = "style-id",
            name = "Style name",
            navigation = StyleNavigation(
                tabs = listOf(StyleTabEntry(NavTab.HOME), StyleTabEntry(NavTab.LIBRARY, visible = false)),
                inverted = true,
                transparency = 0.25f,
                floatingBar = StyleFloatingBar(enabled = true, fullWidth = true, horizontalPaddingDp = 20f),
                statusBar = StyleSystemBarProtection(enabled = true, transparency = 0.5f),
                navigationBar = StyleSystemBarProtection(enabled = true, transparency = 0.75f),
                settingsShortcut = StyleSettingsShortcut(home = true, library = true),
            ),
        )

        val written = StyleWriter.write(document) as StyleWriteResult.Written
        val rootKeys = written.text.lines().filter { it.startsWith("  \"") }.map {
            it.trim().removePrefix("\"").substringBefore("\":")
        }
        assertThat(rootKeys).containsExactly(
            "schemaVersion", "id", "name", "app", "home", "pages", "nowPlaying", "navigation",
        ).inOrder()
        val decoded = StyleDecoder.decode(written.text) as StyleDecodeResult.Decoded
        assertThat(decoded.document).isEqualTo(document)
        assertThat(decoded.warnings).isEmpty()
    }

    @Test
    fun `writer rejects portrait rail and unreachable settings`() {
        val portraitRail = StyleDocument(
            id = "style-id",
            name = "Style name",
            navigation = StyleNavigation(
                type = OrientationPair(NavigationType.NAVIGATION_RAIL, NavigationType.NAVIGATION_RAIL),
            ),
        )
        val failure = StyleWriter.write(portraitRail) as StyleWriteResult.Failed
        assertThat(failure.firstMessage).isEqualTo("navigation.type.portrait: Rail is only available in landscape")

        val unreachable = StyleDocument(
            id = "style-id",
            name = "Style name",
            navigation = StyleNavigation(
                tabs = listOf(StyleTabEntry(NavTab.HOME), StyleTabEntry(NavTab.SETTINGS, visible = false)),
            ),
        )
        val missing = StyleWriter.write(unreachable) as StyleWriteResult.Failed
        assertThat(missing.firstMessage).startsWith("navigation.tabs: Settings must stay reachable")
    }
}
