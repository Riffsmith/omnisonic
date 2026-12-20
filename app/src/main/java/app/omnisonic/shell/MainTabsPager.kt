package app.omnisonic.shell

import android.view.ViewConfiguration
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import app.omnisonic.BuildConfig
import app.omnisonic.R
import app.omnisonic.feature.library.browse.LibrarySection
import app.omnisonic.feature.library.home.HomeViewModel
import app.omnisonic.feature.library.ui.HomeRoute
import app.omnisonic.feature.library.ui.LibraryHubScreen
import app.omnisonic.feature.search.search.SearchViewModel
import app.omnisonic.feature.search.ui.SearchRoute
import app.omnisonic.feature.settings.downloads.DownloadSettingsViewModel
import app.omnisonic.feature.settings.history.HistorySettingsViewModel
import app.omnisonic.feature.settings.shell.MainTab
import app.omnisonic.feature.settings.shell.ShellSettingsViewModel
import app.omnisonic.feature.settings.sync.LibrarySyncManagerViewModel
import app.omnisonic.feature.settings.sync.PendingSyncViewModel
import app.omnisonic.feature.settings.transcode.TranscodeSettingsViewModel
import app.omnisonic.feature.settings.ui.ShellSettingsScreen
import app.omnisonic.feature.settings.ui.label
import app.omnisonic.log.LogExport
import app.omnisonic.style.GestureTwin
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.gestureTwins
import app.omnisonic.style.pagerEdgeExclusion

/**
 * Tab+pager pairing (GESTURES.md §4.2): the hoisted [PagerState] is the single
 * source of truth for the selected main tab — tab taps animate it, swipes move
 * it, and the tab bar mirrors it. Swipes honor [TabSwipeMode] through
 * [swipeEnabled] and never claim drags inside the token edge-exclusion strip
 * (UI_SPEC.md §1.2). Tab swipe's button twin is the tab bar itself; the twins
 * below also install "go to tab" accessibility actions on the pager so
 * pointer-free users can switch tabs without swiping (UI_SPEC.md §1.3).
 */
@Composable
internal fun MainTabsPager(
    tabs: List<MainTab>,
    state: PagerState,
    swipeEnabled: Boolean,
    hasProvider: Boolean,
    settingsViewModel: ShellSettingsViewModel,
    historySettingsViewModel: HistorySettingsViewModel,
    downloadSettingsViewModel: DownloadSettingsViewModel?,
    transcodeSettingsViewModel: TranscodeSettingsViewModel? = null,
    syncManagerViewModel: LibrarySyncManagerViewModel,
    pendingSyncViewModel: PendingSyncViewModel,
    searchViewModel: SearchViewModel,
    homeViewModel: HomeViewModel? = null,
    onOpenDownloads: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenStyleEditor: () -> Unit,
    onSelectTab: (MainTab) -> Unit,
    onOpenSection: (LibrarySection) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (Long) -> Unit,
    onOpenGenre: (Long) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    val edgeExclusionPx = with(LocalDensity.current) { tokens.layout.edgeExclusionDp.toPx() }
    val context = LocalContext.current
    val touchSlopPx = remember(context) { ViewConfiguration.get(context).scaledTouchSlop.toFloat() }
    val twins = tabs.map { tab ->
        GestureTwin(
            gestureId = tab.id,
            actionLabel = stringResource(R.string.a11y_go_to_tab, tab.label()),
            twinControlLabel = tab.label(),
        )
    }
    HorizontalPager(
        state = state,
        modifier = modifier
            .pagerEdgeExclusion(edgeExclusionPx, touchSlopPx)
            .gestureTwins(twins) { gestureId -> MainTab.fromId(gestureId)?.let(onSelectTab) },
        userScrollEnabled = swipeEnabled,
    ) { page ->
        when (val tab = tabs[page]) {
            // TODO 7a: Home renders the style's ordered, hideable sections over
            // the 7a0 read model. The no-provider setup state stays the shell's
            // (it owns `hasProvider`), so it is picked here, before Home composes;
            // the ViewModel is hoisted by the host like every other tab's.
            MainTab.HOME -> when {
                !hasProvider -> HomePlaceholder(hasProvider = false, onSetup = onOpenSetup)
                homeViewModel != null -> HomeRoute(viewModel = homeViewModel)
                else -> HomePlaceholder(hasProvider = true, onSetup = onOpenSetup)
            }
            MainTab.LIBRARY -> LibraryHubScreen(
                onOpenSection = onOpenSection,
                onOpenHistory = onOpenHistory,
            )
            MainTab.SEARCH -> SearchRoute(
                viewModel = searchViewModel,
                // Settled, user-selected state: a tab tap animates through
                // Search, and the transient currentPage must never autofocus
                // that pass-through (search-tab-fixes.md B1).
                isActive = state.settledPage == page && !state.isScrollInProgress,
                onOpenAlbum = onOpenAlbum,
                onOpenArtist = onOpenArtist,
                onOpenGenre = onOpenGenre,
                onOpenPlaylist = onOpenPlaylist,
            )
            MainTab.SETTINGS -> ShellSettingsScreen(
                appVersion = BuildConfig.VERSION_NAME,
                onOpenProviders = onOpenSetup,
                onOpenDownloads = onOpenDownloads,
                onOpenStyleEditor = onOpenStyleEditor,
                syncViewModel = syncManagerViewModel,
                pendingSyncViewModel = pendingSyncViewModel,
                viewModel = settingsViewModel,
                historySettingsViewModel = historySettingsViewModel,
                downloadSettingsViewModel = downloadSettingsViewModel,
                transcodeSettingsViewModel = transcodeSettingsViewModel,
                onShareLogs = { LogExport.shareIntent(context)?.let(context::startActivity) },
            )
        }
    }
}
