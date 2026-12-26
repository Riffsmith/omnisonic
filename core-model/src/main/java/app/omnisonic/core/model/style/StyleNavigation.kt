package app.omnisonic.core.model.style

/**
 * Shell navigation composition, tabs and chrome (`docs/omnisonic/style/style-schema.md`
 * §Navigation). The model stores only closed semantic tokens; route strings and
 * surface rendering stay in the app shell.
 */
data class StyleNavigation(
    val tabs: List<StyleTabEntry> = DEFAULT_TABS,
    val type: OrientationPair<NavigationType> = OrientationPair(
        portrait = NavigationType.BOTTOM_BAR,
        landscape = NavigationType.NAVIGATION_RAIL,
    ),
    val inverted: Boolean = false,
    val transparency: Float = 0f,
    val floatingBar: StyleFloatingBar = StyleFloatingBar(),
    val statusBar: StyleSystemBarProtection = StyleSystemBarProtection(),
    val navigationBar: StyleSystemBarProtection = StyleSystemBarProtection(),
    val settingsShortcut: StyleSettingsShortcut = StyleSettingsShortcut(),
) {
    companion object {
        val DEFAULT_TABS: List<StyleTabEntry> = NavTab.DEFAULT.map { StyleTabEntry(it) }
    }
}

data class StyleTabEntry(
    val tab: NavTab = NavTab.HOME,
    val visible: Boolean = true,
)

enum class NavTab {
    HOME,
    LIBRARY,
    SEARCH,
    SETTINGS;

    companion object {
        val DEFAULT: List<NavTab> = listOf(HOME, LIBRARY, SEARCH, SETTINGS)
    }
}

enum class NavigationType { BOTTOM_BAR, NAVIGATION_RAIL }

data class StyleFloatingBar(
    val enabled: Boolean = false,
    val fullWidth: Boolean = false,
    val horizontalPaddingDp: Float = 16f,
)

data class StyleSystemBarProtection(
    val enabled: Boolean = false,
    val transparency: Float = 0f,
)

data class StyleSettingsShortcut(
    val home: Boolean = false,
    val library: Boolean = false,
)
