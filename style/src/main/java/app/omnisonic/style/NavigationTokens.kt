package app.omnisonic.style

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.NavTab
import app.omnisonic.core.model.style.NavigationType
import app.omnisonic.core.model.style.StyleNavigation

@Immutable
data class NavigationTabToken(
    val tab: NavTab,
    val visible: Boolean = true,
)

@Immutable
data class ResolvedFloatingBarTokens(
    val enabled: Boolean = false,
    val fullWidth: Boolean = false,
    val horizontalPadding: Dp = 16.dp,
)

@Immutable
data class ResolvedSystemBarProtectionTokens(
    val enabled: Boolean = false,
    val alpha: Float = 1f,
)

@Immutable
data class ResolvedSettingsShortcutTokens(
    val home: Boolean = false,
    val library: Boolean = false,
)

@Immutable
data class ResolvedNavigationTokens(
    val tabs: List<NavigationTabToken> = DefaultNavigationTokens.tabs,
    val portraitType: NavigationLayout = NavigationLayout.BOTTOM_BAR,
    val landscapeType: NavigationLayout = NavigationLayout.RAIL,
    val inverted: Boolean = false,
    val floatingBar: ResolvedFloatingBarTokens = ResolvedFloatingBarTokens(),
    val statusBar: ResolvedSystemBarProtectionTokens = ResolvedSystemBarProtectionTokens(),
    val navigationBar: ResolvedSystemBarProtectionTokens = ResolvedSystemBarProtectionTokens(),
    val settingsShortcut: ResolvedSettingsShortcutTokens = ResolvedSettingsShortcutTokens(),
) {
    val visibleTabs: List<NavTab>
        get() = tabs.filter { it.visible }.map { it.tab }

    fun typeFor(isLandscape: Boolean): NavigationLayout =
        if (isLandscape) landscapeType else portraitType
}

val DefaultNavigationTokens: ResolvedNavigationTokens = resolveNavigationTokens(StyleNavigation())

fun resolveNavigationTokens(navigation: StyleNavigation): ResolvedNavigationTokens =
    ResolvedNavigationTokens(
        tabs = navigation.tabs.map { NavigationTabToken(it.tab, it.visible) },
        portraitType = navigation.type.portrait.toNavigationLayout(),
        landscapeType = navigation.type.landscape.toNavigationLayout(),
        inverted = navigation.inverted,
        floatingBar = ResolvedFloatingBarTokens(
            enabled = navigation.floatingBar.enabled,
            fullWidth = navigation.floatingBar.fullWidth,
            horizontalPadding = navigation.floatingBar.horizontalPaddingDp.dp,
        ),
        statusBar = resolveSystemBarProtection(navigation.statusBar),
        navigationBar = resolveSystemBarProtection(navigation.navigationBar),
        settingsShortcut = ResolvedSettingsShortcutTokens(
            home = navigation.settingsShortcut.home,
            library = navigation.settingsShortcut.library,
        ),
    )

private fun NavigationType.toNavigationLayout(): NavigationLayout = when (this) {
    NavigationType.BOTTOM_BAR -> NavigationLayout.BOTTOM_BAR
    NavigationType.NAVIGATION_RAIL -> NavigationLayout.RAIL
}

private fun resolveSystemBarProtection(
    protection: app.omnisonic.core.model.style.StyleSystemBarProtection,
): ResolvedSystemBarProtectionTokens = ResolvedSystemBarProtectionTokens(
    enabled = protection.enabled,
    alpha = (1f - protection.transparency).coerceIn(0f, 1f),
)
