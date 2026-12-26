package app.omnisonic.feature.settings.styleeditor

import androidx.annotation.StringRes
import app.omnisonic.core.data.style.StyleRevision
import app.omnisonic.core.model.style.NavTab
import app.omnisonic.core.model.style.NavigationType
import app.omnisonic.core.model.style.StyleFloatingBar
import app.omnisonic.core.model.style.StyleNavigation
import app.omnisonic.core.model.style.StyleSettingsShortcut
import app.omnisonic.core.model.style.StyleSystemBarProtection
import app.omnisonic.feature.settings.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** Which orientation a navigation-type choice writes (`navigation.type.<side>`). */
enum class StyleEditorNavigationOrientation { PORTRAIT, LANDSCAPE }

/** Per-control reset scopes inside the Navigation area. */
enum class StyleEditorNavigationField(val path: String) {
    TABS("navigation.tabs"),
    TYPE_PORTRAIT("navigation.type.portrait"),
    TYPE_LANDSCAPE("navigation.type.landscape"),
    INVERTED("navigation.inverted"),
    TRANSPARENCY("navigation.transparency"),
    FLOATING_BAR("navigation.floatingBar"),
    STATUS_BAR("navigation.statusBar"),
    NAVIGATION_BAR("navigation.navigationBar"),
    HOME_SETTINGS_SHORTCUT("navigation.settingsShortcut.home"),
    LIBRARY_SETTINGS_SHORTCUT("navigation.settingsShortcut.library"),
}

/** One stored tab row; hidden tabs keep their stored position. */
data class StyleEditorNavigationTabRow(
    val tab: NavTab,
    val visible: Boolean,
    val canMoveUp: Boolean,
    val canMoveDown: Boolean,
    val canHide: Boolean,
)

/**
 * The Navigation area state: the stored tab order split into visible rows and
 * the Hidden tabs section, the chrome controls and their base values for reset,
 * the command failure and the blocking Hide Settings warning state.
 */
data class StyleEditorNavigationState(
    val activeId: String? = null,
    val revision: StyleRevision? = null,
    val navigation: StyleNavigation = StyleNavigation(),
    val baseNavigation: StyleNavigation? = null,
    val rows: List<StyleEditorNavigationTabRow> = emptyList(),
    val hiddenRows: List<StyleEditorNavigationTabRow> = emptyList(),
    val hideSettingsWarningVisible: Boolean = false,
    val hideSettingsInlineWarning: Boolean = false,
    val hideSettingsWarningSuppressed: Boolean = false,
    val pending: Boolean = false,
    val failure: StyleEditorCommandFailure? = null,
) {
    val canResetTabs: Boolean get() = baseNavigation != null && navigation.tabs != baseNavigation.tabs
    val canResetNavigation: Boolean get() = baseNavigation != null && navigation != baseNavigation

    fun canReset(field: StyleEditorNavigationField): Boolean {
        val base = baseNavigation ?: return false
        if (activeId == null) return false
        return when (field) {
            StyleEditorNavigationField.TABS -> navigation.tabs != base.tabs
            StyleEditorNavigationField.TYPE_PORTRAIT ->
                navigation.type.portrait != base.type.portrait
            StyleEditorNavigationField.TYPE_LANDSCAPE ->
                navigation.type.landscape != base.type.landscape
            StyleEditorNavigationField.INVERTED -> navigation.inverted != base.inverted
            StyleEditorNavigationField.TRANSPARENCY -> navigation.transparency != base.transparency
            StyleEditorNavigationField.FLOATING_BAR -> navigation.floatingBar != base.floatingBar
            StyleEditorNavigationField.STATUS_BAR -> navigation.statusBar != base.statusBar
            StyleEditorNavigationField.NAVIGATION_BAR -> navigation.navigationBar != base.navigationBar
            StyleEditorNavigationField.HOME_SETTINGS_SHORTCUT ->
                navigation.settingsShortcut.home != base.settingsShortcut.home
            StyleEditorNavigationField.LIBRARY_SETTINGS_SHORTCUT ->
                navigation.settingsShortcut.library != base.settingsShortcut.library
        }
    }
}

/** Persists the "Do not show again" choice of the Hide Settings warning. */
interface NavigationWarningPreferences {
    val hideSettingsWarningSuppressed: Flow<Boolean>
    suspend fun setHideSettingsWarningSuppressed(suppressed: Boolean)
}

/** In-memory fallback used by test view models and previews. */
class InMemoryNavigationWarningPreferences : NavigationWarningPreferences {
    private val suppressed = MutableStateFlow(false)
    override val hideSettingsWarningSuppressed: Flow<Boolean> = suppressed
    override suspend fun setHideSettingsWarningSuppressed(suppressed: Boolean) {
        this.suppressed.value = suppressed
    }
}

@get:StringRes
internal val NavTab.labelRes: Int
    get() = when (this) {
        NavTab.HOME -> R.string.style_editor_navigation_tab_home
        NavTab.LIBRARY -> R.string.style_editor_navigation_tab_library
        NavTab.SEARCH -> R.string.style_editor_navigation_tab_search
        NavTab.SETTINGS -> R.string.style_editor_navigation_tab_settings
    }

@get:StringRes
internal val StyleEditorNavigationOrientation.labelRes: Int
    get() = when (this) {
        StyleEditorNavigationOrientation.PORTRAIT -> R.string.style_editor_library_portrait
        StyleEditorNavigationOrientation.LANDSCAPE -> R.string.style_editor_library_landscape
    }

@get:StringRes
internal val NavigationType.labelRes: Int
    get() = when (this) {
        NavigationType.BOTTOM_BAR -> R.string.style_editor_navigation_bottom_bar
        NavigationType.NAVIGATION_RAIL -> R.string.style_editor_navigation_rail
    }

internal fun visibleNavigationTabs(navigation: StyleNavigation): Set<NavTab> =
    navigation.tabs.filter { it.visible }.map { it.tab }.toSet()

internal fun settingsReachable(navigation: StyleNavigation): Boolean {
    val visible = visibleNavigationTabs(navigation)
    if (NavTab.SETTINGS in visible) return true
    val shortcut = navigation.settingsShortcut
    return (shortcut.home && NavTab.HOME in visible) ||
        (shortcut.library && NavTab.LIBRARY in visible)
}

internal fun hasVisibleHomeOrLibrary(navigation: StyleNavigation): Boolean {
    val visible = visibleNavigationTabs(navigation)
    return NavTab.HOME in visible || NavTab.LIBRARY in visible
}

internal fun canHideNavigationTab(navigation: StyleNavigation, tab: NavTab): Boolean {
    val entry = navigation.tabs.firstOrNull { it.tab == tab } ?: return false
    if (!entry.visible) return false
    return when (tab) {
        NavTab.HOME, NavTab.LIBRARY -> hasVisibleHomeOrLibrary(
            navigation.copy(
                tabs = navigation.tabs.map {
                    if (it.tab == tab) it.copy(visible = false) else it
                },
            ),
        )

        NavTab.SEARCH -> true
        // Settings keeps its Hide button so a blocked attempt can explain why.
        NavTab.SETTINGS -> true
    }
}

internal fun navigationTabRows(navigation: StyleNavigation): List<StyleEditorNavigationTabRow> =
    navigation.tabs.mapIndexed { index, entry ->
        StyleEditorNavigationTabRow(
            tab = entry.tab,
            visible = entry.visible,
            canMoveUp = index > 0 && navigation.tabs[index - 1].visible,
            canMoveDown = index < navigation.tabs.lastIndex && navigation.tabs[index + 1].visible,
            canHide = canHideNavigationTab(navigation, entry.tab),
        )
    }

internal fun StyleNavigation.withTabMoved(tab: NavTab, offset: Int): StyleNavigation? {
    if (offset != -1 && offset != 1) return null
    val index = tabs.indexOfFirst { it.tab == tab }
    if (index < 0) return null
    val target = index + offset
    if (target !in tabs.indices) return null
    if (!tabs[target].visible) return null
    val next = tabs.toMutableList()
    val moved = next.removeAt(index)
    next.add(target, moved)
    return copy(tabs = next)
}

internal fun StyleNavigation.withTabVisible(tab: NavTab, visible: Boolean): StyleNavigation? {
    val index = tabs.indexOfFirst { it.tab == tab }
    if (index < 0) return null
    if (tabs[index].visible == visible) return null
    val next = tabs.toMutableList()
    next[index] = next[index].copy(visible = visible)
    return copy(tabs = next)
}

internal fun StyleNavigation.withType(
    orientation: StyleEditorNavigationOrientation,
    type: NavigationType,
): StyleNavigation = copy(
    type = when (orientation) {
        StyleEditorNavigationOrientation.PORTRAIT -> this.type.copy(portrait = type)
        StyleEditorNavigationOrientation.LANDSCAPE -> this.type.copy(landscape = type)
    },
)

internal fun StyleNavigation.withFloatingBar(floatingBar: StyleFloatingBar): StyleNavigation =
    copy(floatingBar = floatingBar)

internal fun StyleNavigation.withStatusBar(protection: StyleSystemBarProtection): StyleNavigation =
    copy(statusBar = protection)

internal fun StyleNavigation.withNavigationBar(protection: StyleSystemBarProtection): StyleNavigation =
    copy(navigationBar = protection)

internal fun StyleNavigation.withSettingsShortcut(shortcut: StyleSettingsShortcut): StyleNavigation =
    copy(settingsShortcut = shortcut)
