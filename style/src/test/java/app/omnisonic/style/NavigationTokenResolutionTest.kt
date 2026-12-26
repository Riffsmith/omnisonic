package app.omnisonic.style

import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.NavTab
import app.omnisonic.core.model.style.NavigationType
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleFloatingBar
import app.omnisonic.core.model.style.StyleNavigation
import app.omnisonic.core.model.style.StyleSettingsShortcut
import app.omnisonic.core.model.style.StyleSystemBarProtection
import app.omnisonic.core.model.style.StyleTabEntry
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class NavigationTokenResolutionTest {

    private fun resolved(navigation: StyleNavigation): StyleTokens =
        StyleTokenResolver.resolve(
            StyleDocument(id = "style-id", name = "Style name", navigation = navigation),
        )

    @Test
    fun `default navigation resolves to the base navigation tokens`() {
        val tokens = resolved(StyleNavigation())

        assertThat(tokens.navigation).isEqualTo(DefaultNavigationTokens)
        assertThat(tokens.navigation.visibleTabs)
            .containsExactly(NavTab.HOME, NavTab.LIBRARY, NavTab.SEARCH, NavTab.SETTINGS)
            .inOrder()
        assertThat(tokens.layout.navigationFor(isLandscape = false))
            .isEqualTo(NavigationLayout.BOTTOM_BAR)
        assertThat(tokens.layout.navigationFor(isLandscape = true))
            .isEqualTo(NavigationLayout.RAIL)
        assertThat(tokens.surfaces.navBar.alpha).isEqualTo(1f)
    }

    @Test
    fun `navigation chrome maps types visibility transparency and shortcuts`() {
        val tokens = resolved(
            StyleNavigation(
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
                transparency = 0.35f,
                floatingBar = StyleFloatingBar(
                    enabled = true,
                    fullWidth = true,
                    horizontalPaddingDp = 24f,
                ),
                statusBar = StyleSystemBarProtection(enabled = true, transparency = 0.25f),
                navigationBar = StyleSystemBarProtection(enabled = true, transparency = 1f),
                settingsShortcut = StyleSettingsShortcut(home = true, library = false),
            ),
        )

        assertThat(tokens.navigation.tabs.map { it.tab })
            .containsExactly(NavTab.LIBRARY, NavTab.HOME, NavTab.SEARCH, NavTab.SETTINGS)
            .inOrder()
        assertThat(tokens.navigation.visibleTabs)
            .containsExactly(NavTab.LIBRARY, NavTab.HOME)
            .inOrder()
        assertThat(tokens.navigation.typeFor(isLandscape = false))
            .isEqualTo(NavigationLayout.BOTTOM_BAR)
        assertThat(tokens.navigation.typeFor(isLandscape = true))
            .isEqualTo(NavigationLayout.BOTTOM_BAR)
        assertThat(tokens.navigation.inverted).isTrue()
        assertThat(tokens.layout.navigationFor(isLandscape = true))
            .isEqualTo(NavigationLayout.BOTTOM_BAR)
        assertThat(tokens.surfaces.navBar.alpha).isWithin(0.001f).of(0.65f)
        assertThat(tokens.navigation.floatingBar.enabled).isTrue()
        assertThat(tokens.navigation.floatingBar.fullWidth).isTrue()
        assertThat(tokens.navigation.floatingBar.horizontalPadding).isEqualTo(24.dp)
        assertThat(tokens.navigation.statusBar.enabled).isTrue()
        assertThat(tokens.navigation.statusBar.alpha).isWithin(0.001f).of(0.75f)
        assertThat(tokens.navigation.navigationBar.enabled).isTrue()
        assertThat(tokens.navigation.navigationBar.alpha).isWithin(0.001f).of(0f)
        assertThat(tokens.navigation.settingsShortcut.home).isTrue()
        assertThat(tokens.navigation.settingsShortcut.library).isFalse()
    }
}
