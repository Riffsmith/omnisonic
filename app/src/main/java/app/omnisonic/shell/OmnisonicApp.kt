package app.omnisonic.shell

import android.content.res.Configuration
import android.util.Log
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.omnisonic.core.data.backup.SafBackupDocumentSink
import app.omnisonic.core.data.style.SafStyleImportSource
import app.omnisonic.core.model.style.NavTab
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.feature.library.browse.LibraryBrowseViewModel
import app.omnisonic.feature.library.browse.LibrarySection
import app.omnisonic.feature.library.detail.DetailViewModel
import app.omnisonic.feature.library.history.HistoryViewModel
import app.omnisonic.feature.library.home.HomeViewModel
import app.omnisonic.feature.library.miniplayer.MiniPlayerUiState
import app.omnisonic.feature.library.miniplayer.MiniPlayerViewModel
import app.omnisonic.feature.library.nowplaying.DEFAULT_SEEK_STEP_MS
import app.omnisonic.feature.library.nowplaying.NowPlayingViewModel
import app.omnisonic.feature.library.nowplaying.PlayerActionCommands
import app.omnisonic.feature.downloads.workspace.DownloadsRoute
import app.omnisonic.feature.downloads.workspace.DownloadsViewModel
import app.omnisonic.feature.library.downloads.LibraryDownloadActionsViewModel
import app.omnisonic.feature.library.queue.QueueViewModel
import app.omnisonic.feature.library.ui.AlbumDetailRoute
import app.omnisonic.feature.library.ui.ArtistDetailRoute
import app.omnisonic.feature.library.ui.GenreDetailRoute
import app.omnisonic.feature.library.ui.HistoryRoute
import app.omnisonic.feature.library.ui.LibrarySectionRoute
import app.omnisonic.feature.library.ui.MiniPlayerBar
import app.omnisonic.feature.library.ui.NowPlayingRoute
import app.omnisonic.feature.library.ui.PlayerSheetDrag
import app.omnisonic.feature.library.ui.PlaylistDetailRoute
import app.omnisonic.feature.library.ui.QueueRoute
import app.omnisonic.feature.search.search.SearchViewModel
import app.omnisonic.feature.library.ui.LibraryHubScreen
import app.omnisonic.feature.settings.downloads.DownloadSettingsViewModel
import app.omnisonic.feature.settings.history.HistorySettingsViewModel
import app.omnisonic.feature.settings.providers.ProviderSetupRoute
import app.omnisonic.feature.settings.providers.ProviderSetupViewModel
import app.omnisonic.feature.settings.shell.MainTab
import app.omnisonic.log.LogExport
import app.omnisonic.feature.settings.styleeditor.StyleEditorArea
import app.omnisonic.feature.settings.styleeditor.StyleEditorAreaRoute
import app.omnisonic.feature.settings.styleeditor.StyleEditorCompactCallbacks
import app.omnisonic.feature.settings.styleeditor.StyleEditorHubRoute
import app.omnisonic.feature.settings.styleeditor.StyleEditorImportExportCallbacks
import app.omnisonic.feature.settings.styleeditor.StyleEditorNavigationCallbacks
import app.omnisonic.feature.settings.styleeditor.StyleEditorViewModel
import app.omnisonic.feature.settings.sync.LibrarySyncManagerViewModel
import app.omnisonic.feature.settings.sync.LibrarySyncStepRoute
import app.omnisonic.feature.settings.sync.LibrarySyncStepViewModel
import app.omnisonic.feature.settings.sync.PendingSyncViewModel
import app.omnisonic.feature.settings.transcode.TranscodeSettingsViewModel
import app.omnisonic.feature.settings.ui.ShellSettingsScreen
import app.omnisonic.feature.settings.R
import app.omnisonic.feature.settings.shell.ShellSettingsViewModel
import app.omnisonic.feature.settings.ui.label
import app.omnisonic.BuildConfig
import app.omnisonic.R as AppR
import app.omnisonic.share.StyleExportShare
import app.omnisonic.style.DefaultStyleTokenSource
import app.omnisonic.style.NavigationLabelMode
import app.omnisonic.style.NavigationLayout
import app.omnisonic.style.ObservableStyleTokenSource
import app.omnisonic.style.ResolvedFloatingBarTokens
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.TabSwipeMode
import app.omnisonic.style.rememberSwipeZoneRegistry
import app.omnisonic.style.toEasing
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun OmnisonicApp(
    viewModel: ShellViewModel = hiltViewModel(),
    providerSetupViewModel: ProviderSetupViewModel = hiltViewModel(),
    syncManagerViewModel: LibrarySyncManagerViewModel = hiltViewModel(),
    pendingSyncViewModel: PendingSyncViewModel = hiltViewModel(),
    miniPlayerViewModel: MiniPlayerViewModel = hiltViewModel(),
    searchViewModel: SearchViewModel = hiltViewModel(),
    homeViewModel: HomeViewModel = hiltViewModel(),
    openDownloadsRequest: Boolean = false,
    onOpenDownloadsHandled: () -> Unit = {},
    tokenSource: ObservableStyleTokenSource = DefaultStyleTokenSource,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val miniPlayer by miniPlayerViewModel.state.collectAsStateWithLifecycle()
    val miniPlayerAlbumTitle by miniPlayerViewModel.albumTitle.collectAsStateWithLifecycle()
    OmnisonicTheme(source = tokenSource) {
        SystemBarAppearance(MaterialTheme.colorScheme.background)
        val shell = state
        if (shell == null) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {}
        } else {
            OmnisonicShell(
                state = shell,
                settingsViewModel = hiltViewModel(),
                historySettingsViewModel = hiltViewModel(),
                providerSetupViewModel = providerSetupViewModel,
                browseViewModel = hiltViewModel(),
                syncManagerViewModel = syncManagerViewModel,
                pendingSyncViewModel = pendingSyncViewModel,
                searchViewModel = searchViewModel,
                homeViewModel = homeViewModel,
                miniPlayerState = miniPlayer,
                miniPlayerAlbumTitle = miniPlayerAlbumTitle,
                // T8R-C2: these are the compact transport's event seam only.
                // The shell dispatches every slot through PlayerActionCommands,
                // so the callback must not also command playback (one command,
                // one event).
                onMiniPlayerTogglePlayPause = {
                    viewModel.logUserAction("mini-player:toggle")
                },
                onMiniPlayerPrevious = {
                    viewModel.logUserAction("mini-player:previous")
                },
                onMiniPlayerNext = {
                    viewModel.logUserAction("mini-player:next")
                },
                libraryDownloadViewModelProvider = { hiltViewModel() },
                downloadSettingsViewModelProvider = { hiltViewModel() },
                transcodeSettingsViewModelProvider = { hiltViewModel() },
                onRouteChanged = viewModel::logNavigation,
                onUserAction = viewModel::logUserAction,
                openDownloadsRequest = openDownloadsRequest,
                onOpenDownloadsHandled = onOpenDownloadsHandled,
                onStyleOfferShown = viewModel::markStyleOfferSeen,
                onDismissStyleOffer = viewModel::markStyleOfferSeen,
            )
        }
    }
}

/**
 * The pager page index is the selected main tab (GESTURES.md §4.2); the
 * NavHost keeps the §5 route table resolvable and hosts the non-tab
 * destinations. Tab taps animate the pager and move the back stack, a settled
 * swipe follows the route, and route arrivals (deep links, back pops) snap the
 * idle pager. [navController] and [sheetState] are test seams; production code
 * lets the shell remember its own.
 */
@Composable
fun OmnisonicShell(
    state: ShellUiState,
    settingsViewModel: ShellSettingsViewModel,
    historySettingsViewModel: HistorySettingsViewModel,
    providerSetupViewModel: ProviderSetupViewModel,
    browseViewModel: LibraryBrowseViewModel,
    syncManagerViewModel: LibrarySyncManagerViewModel,
    pendingSyncViewModel: PendingSyncViewModel,
    searchViewModel: SearchViewModel,
    homeViewModel: HomeViewModel? = null,
    miniPlayerState: MiniPlayerUiState = MiniPlayerUiState(),
    miniPlayerAlbumTitle: String? = null,
    onMiniPlayerTogglePlayPause: () -> Unit = {},
    onMiniPlayerPrevious: () -> Unit = {},
    onMiniPlayerNext: () -> Unit = {},
    navController: NavHostController? = null,
    sheetState: PlayerSheetState? = null,
    syncStepViewModelProvider: @Composable () -> LibrarySyncStepViewModel = { hiltViewModel() },
    detailViewModelProvider: @Composable () -> DetailViewModel = { hiltViewModel() },
    nowPlayingViewModelProvider: @Composable () -> NowPlayingViewModel = { hiltViewModel() },
    queueViewModelProvider: @Composable () -> QueueViewModel = { hiltViewModel() },
    historyViewModelProvider: @Composable () -> HistoryViewModel = { hiltViewModel() },
    downloadsViewModelProvider: @Composable () -> DownloadsViewModel = { hiltViewModel() },
    libraryDownloadViewModelProvider: @Composable () -> LibraryDownloadActionsViewModel? = { null },
    downloadSettingsViewModelProvider: @Composable () -> DownloadSettingsViewModel? = { null },
    transcodeSettingsViewModelProvider: @Composable () -> TranscodeSettingsViewModel? = { null },
    onRouteChanged: (String) -> Unit = {},
    onUserAction: (String) -> Unit = {},
    openDownloadsRequest: Boolean = false,
    onOpenDownloadsHandled: () -> Unit = {},
    onStyleOfferShown: () -> Unit = {},
    onDismissStyleOffer: () -> Unit = {},
    styleEditorViewModelProvider: (@Composable () -> StyleEditorViewModel)? = null,
) {
    val controller = navController ?: rememberNavController()
    val editorViewModelProvider: @Composable () -> StyleEditorViewModel =
        styleEditorViewModelProvider ?: { defaultStyleEditorViewModel(controller) }
    val backStackEntry by controller.currentBackStackEntryAsState()
    val tokens = OmnisonicTheme.tokens
    val isLandscape =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val navLayout = tokens.navigation.typeFor(isLandscape)
    val labelMode = tokens.layout.labelModeFor(isLandscape)
    val swipeEnabled = tokens.layout.tabSwipeModeFor(isLandscape) == TabSwipeMode.ENABLED
    val tabRoutes = remember { MainTab.entries.map { it.id }.toSet() }
    val currentRouteForTabs = backStackEntry?.destination?.route ?: state.startRoute
    val showingHiddenSettings = currentRouteForTabs == ShellRoutes.SETTINGS &&
        MainTab.SETTINGS !in state.tabs
    val showingTabs = currentRouteForTabs in tabRoutes && !showingHiddenSettings

    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(
        initialPage = state.tabs.indexOfFirst { it.id == state.startRoute }.coerceAtLeast(0),
    ) {
        state.tabs.size
    }

    val onTabSelect: (String) -> Unit = { route ->
        controller.navigate(route) {
            popUpTo(controller.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val onTabTapped: (MainTab) -> Unit = { tab ->
        onUserAction("tab:${tab.id}")
        val index = state.tabs.indexOf(tab)
        if (index >= 0) {
            scope.launch { pagerState.animateScrollToPage(index) }
        }
        onTabSelect(tab.id)
    }

    LaunchedEffect(pagerState, state.tabs) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val tab = state.tabs.getOrNull(page) ?: return@collect
            val route = backStackEntry?.destination?.route ?: state.startRoute
            if (route in tabRoutes && tab.id != route) {
                onTabSelect(tab.id)
            }
        }
    }
    LaunchedEffect(pagerState, state.tabs) {
        snapshotFlow { backStackEntry?.destination?.route }.collect { route ->
            val index = state.tabs.indexOfFirst { it.id == route }
            if (index >= 0 && !pagerState.isScrollInProgress && pagerState.currentPage != index) {
                pagerState.scrollToPage(index)
            }
        }
    }
    LaunchedEffect(state.tabs) {
        val route = backStackEntry?.destination?.route ?: state.startRoute
        if (route in tabRoutes && state.tabs.none { it.id == route } &&
            !(route == ShellRoutes.SETTINGS && showingHiddenSettings)
        ) {
            state.tabs.firstOrNull()?.let { onTabSelect(it.id) }
        }
    }

    // Notification content intent: cold and warm launches arrive as the same
    // request, so one effect navigates the extend-only downloads route and
    // hands back consumption. Back then behaves like any pushed destination.
    LaunchedEffect(openDownloadsRequest) {
        if (openDownloadsRequest) {
            controller.navigate(ShellRoutes.DOWNLOADS) { launchSingleTop = true }
            onOpenDownloadsHandled()
        }
    }

    val swipeZoneRegistry = rememberSwipeZoneRegistry()
    val currentRoute = backStackEntry?.destination?.route ?: state.startRoute
    // D-120: the direct player destination is a full-window host, so the shell
    // does not consume its system-bar inset; every other destination keeps it.
    val contentInset = shellContentInset(currentRoute)
    LaunchedEffect(currentRoute) { onRouteChanged(currentRoute) }
    val showMiniPlayer = miniPlayerState.isVisible && currentRoute != ShellRoutes.NOW_PLAYING
    // D-123 Q23: the offer is marked seen when it is first presented, so it
    // appears exactly once even when it is dismissed or ignored. The local latch
    // keeps it on screen after the persisted flag flips, until the user opens or
    // dismisses it; it is saveable so an Activity recreation mid-offer does not
    // lose it, and the flag itself prevents any later presentation.
    var offerPresented by rememberSaveable { mutableStateOf(false) }
    var offerDismissed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.styleOfferVisible) {
        if (state.styleOfferVisible) {
            offerPresented = true
            onStyleOfferShown()
        }
    }

    // The player is a shell-level sheet (ui/player-sheet.md §1): it slides with
    // the finger over the current route instead of navigating to it, so the
    // route underneath stays composed and is revealed by a downward drag.
    val sheet = sheetState ?: rememberPlayerSheetState()
    val context = LocalContext.current
    // One fling gate for every sheet release (PlayerSheetRules.settleTarget and
    // pullTarget): the device's own minimum fling velocity, so a detent decision
    // does not depend on a fraction of a particular screen height.
    val flingVelocityPx = remember(context) {
        android.view.ViewConfiguration.get(context).scaledMinimumFlingVelocity.toFloat()
    }
    val sheetDrag = remember(sheet, flingVelocityPx) {
        PlayerSheetDrag(
            onDrag = { dy -> sheet.drag(dy) },
            onRelease = { velocityY -> sheet.release(velocityY, flingVelocityPx) },
        )
    }
    val pullCommitPx = with(LocalDensity.current) {
        tokens.layout.sheetPullCommitDistance.toPx()
    }
    val swipeUpTargetDrag = remember(sheet, flingVelocityPx, pullCommitPx) {
        PlayerSheetDrag(
            onDrag = { dy -> sheet.dragFromSwipeUpTarget(dy) },
            onRelease = { velocityY ->
                sheet.releaseFromSwipeUpTarget(velocityY, flingVelocityPx, pullCommitPx)
            },
        )
    }
    // Read through derived state so the target recomposes on the reveal edge,
    // not on every drag frame.
    val swipeUpTargetRevealed by remember(sheet) {
        derivedStateOf { sheet.swipeUpTargetRevealed }
    }
    // The sheet owns back while it is visible (D-34). Navigation's own back
    // handling is registered by the NavHost and is enabled whenever the back
    // stack is deeper than its root, so it wins the dispatcher's newest-first
    // dispatch and pops the hidden route instead of closing the sheet.
    // `NavHostController.enableOnBackPressed` does not reach that handler on
    // navigation-compose 2.8.2 (the NavHost registers its own predictive-back
    // callback), so the sheet's callback is added at the visibility edge —
    // after anything the shell composed before it — and removed again at peek.
    val backDispatcherOwner = LocalOnBackPressedDispatcherOwner.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sheetVisible = sheet.isVisible
    DisposableEffect(backDispatcherOwner, lifecycleOwner, sheet, sheetVisible) {
        val dispatcher = backDispatcherOwner?.onBackPressedDispatcher
        if (!sheetVisible || dispatcher == null) return@DisposableEffect onDispose {}
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = sheet.onBack()
        }
        dispatcher.addCallback(lifecycleOwner, callback)
        onDispose { callback.remove() }
    }

    val nowPlayingSheet: @Composable () -> Unit = {
        NowPlayingRoute(
            viewModel = nowPlayingViewModelProvider(),
            onCollapse = {
                onUserAction("player:collapse")
                sheet.close()
            },
            onOpenQueue = {
                onUserAction("player:open-queue")
                sheet.openSwipeUpTarget()
            },
            onOpenLibrary = {
                onUserAction("player:open-library")
                sheet.close()
                controller.navigateTo(ShellRoutes.LIBRARY)
            },
            sheetDrag = sheetDrag,
        )
    }
    // The swipe-up target is a slot so a later phase can make it configurable
    // (ui/player-sheet.md §4); the queue is only the default. A slot that owns
    // scrollable content opts into the return gesture with the bounded drag.
    val swipeUpTargetSheet: @Composable () -> Unit = {
        QueueRoute(
            viewModel = queueViewModelProvider(),
            onBack = {
                onUserAction("queue:back-to-player")
                sheet.openNowPlaying()
            },
            onOpenLibrary = {
                onUserAction("queue:open-library")
                sheet.close()
                controller.navigateTo(ShellRoutes.LIBRARY)
            },
            sheetDrag = swipeUpTargetDrag,
            isRevealed = swipeUpTargetRevealed,
        )
    }

    val miniPlayer: @Composable (Modifier) -> Unit = { miniModifier ->
        if (showMiniPlayer) {
            // T8C-02: the compact slots dispatch through the same production
            // command matrix as the expanded player, and read the same queue
            // state, so no rendered compact action can silently do nothing.
            val commandsViewModel = nowPlayingViewModelProvider()
            val commandsState by commandsViewModel.state.collectAsStateWithLifecycle()
            val compactSeek = OmnisonicTheme.tokens.nowPlaying.compact.compactChrome?.seek
            val seekBackMs = compactSeek?.backMs ?: DEFAULT_SEEK_STEP_MS
            val seekForwardMs = compactSeek?.forwardMs ?: DEFAULT_SEEK_STEP_MS
            val compactCommands = remember(commandsViewModel, sheet, onUserAction, seekBackMs, seekForwardMs) {
                PlayerActionCommands(
                    viewModel = commandsViewModel,
                    openQueue = {
                        onUserAction("mini-player:open-queue")
                        sheet.openSwipeUpTarget()
                    },
                    openLyrics = commandsViewModel::togglePane,
                    seekBackMs = seekBackMs,
                    seekForwardMs = seekForwardMs,
                )
            }
            // T8R-C2: every compact slot action has exactly one command owner
            // and one event. The three default transport slots emit their
            // documented user-action event through the host callbacks (log
            // only), then this dispatcher issues the single command.
            val onCompactAction: (PlayerAction) -> Unit = { action ->
                when (action) {
                    PlayerAction.PLAY_PAUSE -> onMiniPlayerTogglePlayPause()
                    PlayerAction.PREVIOUS -> onMiniPlayerPrevious()
                    PlayerAction.NEXT -> onMiniPlayerNext()
                    else -> Unit
                }
                compactCommands.dispatch(action)
            }
            // The callbacks are the event seam, not commands, so the bar's
            // preview-only per-slot parameters stay empty: every slot goes
            // through the one dispatcher above.
            MiniPlayerBar(
                state = miniPlayerState,
                swipeZoneRegistry = swipeZoneRegistry,
                onTogglePlayPause = {},
                onPrevious = {},
                onNext = {},
                onExpand = {
                    onUserAction("mini-player:expand")
                    sheet.openNowPlaying()
                },
                modifier = miniModifier,
                sheetDrag = sheetDrag,
                sheetPosition = { sheet.position },
                albumTitle = miniPlayerAlbumTitle,
                shuffleEnabled = commandsState.shuffleEnabled,
                repeatMode = commandsState.repeatMode,
                onAction = onCompactAction,
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { sheet.viewportPx = it.height.toFloat() }
            // Gesture ownership for the sheet (D-25): the shell root sees every
            // pointer stream, including the ones that start on the mini bar while
            // the sheet is still off-screen. It never consumes, so child drag
            // detection is untouched.
            .pointerInput(sheet, flingVelocityPx, pullCommitPx) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.pressed }) {
                            sheet.onPointerDown()
                        } else {
                            sheet.onAllPointersUp(flingVelocityPx, pullCommitPx)
                        }
                    }
                }
            },
    ) {
        if (isLandscape && navLayout == NavigationLayout.RAIL) {
            // Insets are applied once, here: content, mini-player and rail move
            // above the IME together (search-tab-fixes.md §B2). Navigation bars
            // are handled too because targetSdk 36 is edge-to-edge. D-120: the
            // player destination keeps the rail inset but not the content one.
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (contentInset == ShellContentInset.NAVIGATION_BARS) Modifier.navigationBarsPadding() else Modifier)
                    .imePadding(),
            ) {
                if (!tokens.navigation.inverted) {
                    ShellNavRail(
                        tabs = state.tabs,
                        pagerState = pagerState,
                        labelMode = labelMode,
                        onSelect = onTabTapped,
                        modifier = if (contentInset == ShellContentInset.NAVIGATION_BARS) {
                            Modifier
                        } else {
                            Modifier.navigationBarsPadding()
                        },
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    ShellContentArea(
                        state = state,
                        pagerState = pagerState,
                        swipeEnabled = swipeEnabled,
                        showingTabs = showingTabs,
                        showingHiddenSettings = showingHiddenSettings,
                        navController = controller,
                        settingsViewModel = settingsViewModel,
                        historySettingsViewModel = historySettingsViewModel,
                        providerSetupViewModel = providerSetupViewModel,
                        browseViewModel = browseViewModel,
                        syncStepViewModelProvider = syncStepViewModelProvider,
                        syncManagerViewModel = syncManagerViewModel,
                        pendingSyncViewModel = pendingSyncViewModel,
                        searchViewModel = searchViewModel,
                        homeViewModel = homeViewModel,
                        detailViewModelProvider = detailViewModelProvider,
                        nowPlayingViewModelProvider = nowPlayingViewModelProvider,
                        queueViewModelProvider = queueViewModelProvider,
                        historyViewModelProvider = historyViewModelProvider,
                        downloadsViewModelProvider = downloadsViewModelProvider,
                        libraryDownloadViewModelProvider = libraryDownloadViewModelProvider,
                        downloadSettingsViewModelProvider = downloadSettingsViewModelProvider,
                        transcodeSettingsViewModelProvider = transcodeSettingsViewModelProvider,
                        onOpenDownloads = { controller.navigateTo(ShellRoutes.DOWNLOADS) },
                        onOpenSetup = { controller.navigateTo(ShellRoutes.PROVIDER_SETUP) },
                        onTabTapped = onTabTapped,
                        onOpenSection = { controller.navigateTo(ShellRoutes.section(it.id)) },
                        onOpenHistory = { controller.navigateTo(ShellRoutes.HISTORY) },
                        onOpenAlbum = { controller.navigateTo(ShellRoutes.album(it)) },
                        onOpenArtist = { controller.navigateTo(ShellRoutes.artist(it)) },
                        onOpenGenre = { controller.navigateTo(ShellRoutes.genre(it)) },
                        onOpenPlaylist = { controller.navigateTo(ShellRoutes.playlist(it)) },
                        onOpenStyleEditor = { controller.navigateTo(ShellRoutes.STYLE_EDITOR) },
                        onPreviewNowPlaying = {
                            onUserAction("style-editor:preview-now-playing")
                            sheet.openNowPlaying()
                        },
                        styleEditorViewModelProvider = styleEditorViewModelProvider,
                        modifier = Modifier.weight(1f),
                    )
                    miniPlayer(Modifier)
                }
                if (tokens.navigation.inverted) {
                    ShellNavRail(
                        tabs = state.tabs,
                        pagerState = pagerState,
                        labelMode = labelMode,
                        onSelect = onTabTapped,
                        modifier = if (contentInset == ShellContentInset.NAVIGATION_BARS) {
                            Modifier
                        } else {
                            Modifier.navigationBarsPadding()
                        },
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (contentInset == ShellContentInset.NAVIGATION_BARS) Modifier.navigationBarsPadding() else Modifier)
                    .imePadding(),
            ) {
                if (navLayout == NavigationLayout.BOTTOM_BAR && tokens.navigation.inverted) {
                    ShellBottomBar(
                        tabs = state.tabs,
                        pagerState = pagerState,
                        labelMode = labelMode,
                        onSelect = onTabTapped,
                    )
                }
                ShellContentArea(
                    state = state,
                    pagerState = pagerState,
                    swipeEnabled = swipeEnabled,
                    showingTabs = showingTabs,
                    showingHiddenSettings = showingHiddenSettings,
                    navController = controller,
                    settingsViewModel = settingsViewModel,
                    historySettingsViewModel = historySettingsViewModel,
                    providerSetupViewModel = providerSetupViewModel,
                    browseViewModel = browseViewModel,
                    syncStepViewModelProvider = syncStepViewModelProvider,
                    syncManagerViewModel = syncManagerViewModel,
                    pendingSyncViewModel = pendingSyncViewModel,
                    searchViewModel = searchViewModel,
                    homeViewModel = homeViewModel,
                    detailViewModelProvider = detailViewModelProvider,
                    nowPlayingViewModelProvider = nowPlayingViewModelProvider,
                    queueViewModelProvider = queueViewModelProvider,
                    historyViewModelProvider = historyViewModelProvider,
                    downloadsViewModelProvider = downloadsViewModelProvider,
                    libraryDownloadViewModelProvider = libraryDownloadViewModelProvider,
                    downloadSettingsViewModelProvider = downloadSettingsViewModelProvider,
                    transcodeSettingsViewModelProvider = transcodeSettingsViewModelProvider,
                    onOpenDownloads = { controller.navigateTo(ShellRoutes.DOWNLOADS) },
                    onOpenSetup = { controller.navigateTo(ShellRoutes.PROVIDER_SETUP) },
                    onTabTapped = onTabTapped,
                    onOpenSection = { controller.navigateTo(ShellRoutes.section(it.id)) },
                    onOpenHistory = { controller.navigateTo(ShellRoutes.HISTORY) },
                    onOpenAlbum = { controller.navigateTo(ShellRoutes.album(it)) },
                    onOpenArtist = { controller.navigateTo(ShellRoutes.artist(it)) },
                    onOpenGenre = { controller.navigateTo(ShellRoutes.genre(it)) },
                    onOpenPlaylist = { controller.navigateTo(ShellRoutes.playlist(it)) },
                    onOpenStyleEditor = { controller.navigateTo(ShellRoutes.STYLE_EDITOR) },
                    onPreviewNowPlaying = {
                        onUserAction("style-editor:preview-now-playing")
                        sheet.openNowPlaying()
                    },
                    styleEditorViewModelProvider = styleEditorViewModelProvider,
                    modifier = Modifier.weight(1f),
                )
                miniPlayer(Modifier)
                if (navLayout == NavigationLayout.BOTTOM_BAR && !tokens.navigation.inverted) {
                    ShellBottomBar(
                        tabs = state.tabs,
                        pagerState = pagerState,
                        labelMode = labelMode,
                        onSelect = onTabTapped,
                    )
                }
            }
        }
        val previewArea = backStackEntry?.arguments?.getString(ShellRoutes.ARG_AREA)
        val gearPage = when {
            currentRoute == ShellRoutes.HOME -> NavTab.HOME
            currentRoute == ShellRoutes.LIBRARY -> NavTab.LIBRARY
            currentRoute == ShellRoutes.STYLE_EDITOR_PREVIEW && previewArea == StyleEditorArea.HOME.id ->
                NavTab.HOME

            currentRoute == ShellRoutes.STYLE_EDITOR_PREVIEW && previewArea == StyleEditorArea.LIBRARY.id ->
                NavTab.LIBRARY

            else -> null
        }
        val gearEnabled = when (gearPage) {
            NavTab.HOME -> tokens.navigation.settingsShortcut.home
            NavTab.LIBRARY -> tokens.navigation.settingsShortcut.library
            else -> false
        }
        if (gearEnabled && !showingHiddenSettings) {
            val endPadding = tokens.layout.pagePadding +
                if (isLandscape && navLayout == NavigationLayout.RAIL && tokens.navigation.inverted) {
                    tokens.layout.railWidth
                } else {
                    0.dp
                }
            SettingsGearButton(
                onClick = {
                    if (MainTab.SETTINGS in state.tabs) {
                        onTabTapped(MainTab.SETTINGS)
                    } else {
                        controller.navigateTo(ShellRoutes.SETTINGS)
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(
                        top = tokens.layout.pagePadding,
                        start = tokens.layout.pagePadding,
                        end = endPadding,
                    ),
            )
        }
        if ((state.styleOfferVisible || offerPresented) && !offerDismissed) {
            StyleOfferCard(
                onOpen = {
                    offerDismissed = true
                    onUserAction("style-offer:open")
                    controller.navigateTo(ShellRoutes.STYLE_EDITOR)
                },
                onDismiss = {
                    offerDismissed = true
                    onDismissStyleOffer()
                },
            )
        }
        PlayerSheetOverlay(
            state = sheet,
            swipeUpTarget = swipeUpTargetSheet,
            nowPlaying = nowPlayingSheet,
        )
        val density = LocalDensity.current
        val statusHeight = with(density) {
            WindowInsets.statusBars.getBottom(this).toDp()
        }
        val navigationHeight = with(density) {
            WindowInsets.navigationBars.getBottom(this).toDp()
        }
        SystemBarProtectionOverlay(
            statusHeight = statusHeight,
            navigationHeight = navigationHeight,
        )
    }
}

@Composable
private fun SettingsGearButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    Surface(
        shape = RoundedCornerShape(tokens.shapes.cornerScale.extraLarge),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = tokens.spacing.xs,
        modifier = modifier,
    ) {
        IconButton(onClick = onClick) {
            Icon(
                imageVector = Icons.Filled.Settings,
                contentDescription = stringResource(AppR.string.open_settings),
            )
        }
    }
}

/**
 * Non-interactive system-bar protection above content and player. Each bar
 * uses its own switch, the resolved style background and alpha, and the real
 * inset height. Padding elsewhere is unchanged.
 */
@Composable
internal fun SystemBarProtectionOverlay(
    statusHeight: Dp,
    navigationHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    val status = tokens.navigation.statusBar
    val navigation = tokens.navigation.navigationBar
    val statusZero = status.enabled && statusHeight <= 0.dp
    val navigationZero = navigation.enabled && navigationHeight <= 0.dp
    LaunchedEffect(statusZero, navigationZero) {
        if (statusZero || navigationZero) {
            Log.w(
                "SystemBarProtection",
                "system bar protection is enabled but the inset height is zero",
            )
        }
    }
    Box(modifier.fillMaxSize()) {
        if (status.enabled && statusHeight > 0.dp) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(statusHeight)
                    .background(MaterialTheme.colorScheme.background.copy(alpha = status.alpha))
                    .testTag("systemBarProtectionStatus"),
            )
        }
        if (navigation.enabled && navigationHeight > 0.dp) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(navigationHeight)
                    .background(MaterialTheme.colorScheme.background.copy(alpha = navigation.alpha))
                    .testTag("systemBarProtectionNavigation"),
            )
        }
    }
}

/**
 * Tab screens live in the pager; the NavHost hosts everything else. The two
 * layers swap z-order instead of composition so both stay alive: while a
 * non-tab route is on top the NavHost draws an opaque background (hiding the
 * pager) and its [inputBarrier] keeps the hidden pager out of the hit path.
 * The barrier never consumes: a Main-pass consumption on this ancestor
 * poisons every child scrollable's Final-pass consumption re-check and
 * cancels slow drag starts (`ui/gesture-contract.md`, task 4e bug record),
 * and the pager's own scrolling is disabled for the duration anyway.
 */
@Composable
private fun ShellContentArea(
    state: ShellUiState,
    pagerState: PagerState,
    swipeEnabled: Boolean,
    showingTabs: Boolean,
    showingHiddenSettings: Boolean,
    navController: NavHostController,
    settingsViewModel: ShellSettingsViewModel,
    historySettingsViewModel: HistorySettingsViewModel,
    providerSetupViewModel: ProviderSetupViewModel,
    browseViewModel: LibraryBrowseViewModel,
    syncStepViewModelProvider: @Composable () -> LibrarySyncStepViewModel,
    syncManagerViewModel: LibrarySyncManagerViewModel,
    pendingSyncViewModel: PendingSyncViewModel,
    searchViewModel: SearchViewModel,
    homeViewModel: HomeViewModel?,
    detailViewModelProvider: @Composable () -> DetailViewModel,
    nowPlayingViewModelProvider: @Composable () -> NowPlayingViewModel,
    queueViewModelProvider: @Composable () -> QueueViewModel,
    historyViewModelProvider: @Composable () -> HistoryViewModel,
    downloadsViewModelProvider: @Composable () -> DownloadsViewModel,
    libraryDownloadViewModelProvider: @Composable () -> LibraryDownloadActionsViewModel?,
    downloadSettingsViewModelProvider: @Composable () -> DownloadSettingsViewModel?,
    transcodeSettingsViewModelProvider: @Composable () -> TranscodeSettingsViewModel? = { null },
    onOpenDownloads: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenStyleEditor: () -> Unit,
    onPreviewNowPlaying: () -> Unit,
    styleEditorViewModelProvider: (@Composable () -> StyleEditorViewModel)? = null,
    onTabTapped: (MainTab) -> Unit,
    onOpenSection: (LibrarySection) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (Long) -> Unit,
    onOpenGenre: (Long) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Box(modifier) {
        ShellNavHost(
            navController = navController,
            startRoute = state.startRoute,
            hasProvider = state.hasProvider,
            settingsViewModel = settingsViewModel,
            providerSetupViewModel = providerSetupViewModel,
            browseViewModel = browseViewModel,
            syncStepViewModelProvider = syncStepViewModelProvider,
            detailViewModelProvider = detailViewModelProvider,
            nowPlayingViewModelProvider = nowPlayingViewModelProvider,
            queueViewModelProvider = queueViewModelProvider,
            historyViewModelProvider = historyViewModelProvider,
            downloadsViewModelProvider = downloadsViewModelProvider,
            libraryDownloadViewModelProvider = libraryDownloadViewModelProvider,
            styleEditorViewModelProvider = styleEditorViewModelProvider
                ?: { defaultStyleEditorViewModel(navController) },
            onPreviewNowPlaying = onPreviewNowPlaying,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(if (showingTabs) 0f else 1f)
                .background(if (showingTabs) Color.Transparent else MaterialTheme.colorScheme.background)
                .then(if (showingTabs) Modifier else Modifier.inputBarrier()),
        )
        MainTabsPager(
            tabs = state.tabs,
            state = pagerState,
            swipeEnabled = swipeEnabled && showingTabs,
            hasProvider = state.hasProvider,
            settingsViewModel = settingsViewModel,
            historySettingsViewModel = historySettingsViewModel,
            downloadSettingsViewModel = downloadSettingsViewModelProvider(),
            transcodeSettingsViewModel = transcodeSettingsViewModelProvider(),
            syncManagerViewModel = syncManagerViewModel,
            pendingSyncViewModel = pendingSyncViewModel,
            searchViewModel = searchViewModel,
            homeViewModel = homeViewModel,
            onOpenDownloads = onOpenDownloads,
            onOpenSetup = onOpenSetup,
            onOpenStyleEditor = onOpenStyleEditor,
            onSelectTab = onTabTapped,
            onOpenSection = onOpenSection,
            onOpenHistory = onOpenHistory,
            onOpenAlbum = onOpenAlbum,
            onOpenArtist = onOpenArtist,
            onOpenGenre = onOpenGenre,
            onOpenPlaylist = onOpenPlaylist,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(if (showingTabs) 1f else 0f),
        )
        if (showingHiddenSettings) {
            Surface(
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2f),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = OmnisonicTheme.tokens.spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                if (!navController.popBackStack()) {
                                    state.tabs.firstOrNull()?.let(onTabTapped)
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.provider_setup_back),
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    ShellSettingsScreen(
                        appVersion = BuildConfig.VERSION_NAME,
                        onOpenProviders = onOpenSetup,
                        onOpenDownloads = onOpenDownloads,
                        onOpenStyleEditor = onOpenStyleEditor,
                        syncViewModel = syncManagerViewModel,
                        pendingSyncViewModel = pendingSyncViewModel,
                        viewModel = settingsViewModel,
                        historySettingsViewModel = historySettingsViewModel,
                        downloadSettingsViewModel = downloadSettingsViewModelProvider(),
                        transcodeSettingsViewModel = transcodeSettingsViewModelProvider(),
                        onShareLogs = {
                            LogExport.shareIntent(context)?.let(context::startActivity)
                        },
                    )
                }
            }
        }
    }
}

/**
 * Hit-path barrier for the destination layer. The pointer-input node alone
 * keeps every touch inside the NavHost bounds from falling through to the
 * hidden pager layer behind it (a direct hit on the top sibling stops the
 * sibling hit test); the lambda stays empty because consuming here would
 * cancel child gesture detection — see [ShellContentArea].
 */
private fun Modifier.inputBarrier(): Modifier = pointerInput(Unit) { }

@Composable
private fun ShellNavRail(
    tabs: List<MainTab>,
    pagerState: PagerState,
    labelMode: NavigationLabelMode,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val navBarStyle = OmnisonicTheme.tokens.surfaces.navBar
    val selectedPage = pagerState.currentPage
    NavigationRail(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = navBarStyle.alpha),
    ) {
        tabs.forEachIndexed { index, tab ->
            NavigationRailItem(
                selected = index == selectedPage,
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon(), contentDescription = tab.label()) },
                label = navItemLabel(labelMode) { Text(tab.label()) },
                alwaysShowLabel = labelMode == NavigationLabelMode.ALL,
            )
        }
    }
}

@Composable
private fun ShellBottomBar(
    tabs: List<MainTab>,
    pagerState: PagerState,
    labelMode: NavigationLabelMode,
    onSelect: (MainTab) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val navBarStyle = tokens.surfaces.navBar
    val containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = navBarStyle.alpha)
    val selectedPage = pagerState.currentPage
    val floating = tokens.navigation.floatingBar
    if (floating.enabled) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = floating.horizontalPadding,
                    vertical = tokens.spacing.xs,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(tokens.shapes.cornerScale.extraLarge),
                color = containerColor,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowElevation = tokens.spacing.xxs,
                modifier = if (floating.fullWidth) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier.wrapContentWidth()
                },
            ) {
                Row(
                    modifier = Modifier
                        .selectableGroup()
                        .padding(
                            horizontal = tokens.spacing.xs,
                            vertical = tokens.spacing.xxs,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        FloatingTabItem(
                            tab = tab,
                            selected = index == selectedPage,
                            labelMode = labelMode,
                            fullWidth = floating.fullWidth,
                            onClick = { onSelect(tab) },
                        )
                    }
                }
            }
        }
    } else {
        NavigationBar(containerColor = containerColor) {
            tabs.forEachIndexed { index, tab ->
                NavigationBarItem(
                    selected = index == selectedPage,
                    onClick = { onSelect(tab) },
                    icon = { Icon(tab.icon(), contentDescription = tab.label()) },
                    label = navItemLabel(labelMode) { Text(tab.label()) },
                    alwaysShowLabel = labelMode == NavigationLabelMode.ALL,
                )
            }
        }
    }
}

@Composable
private fun RowScope.FloatingTabItem(
    tab: MainTab,
    selected: Boolean,
    labelMode: NavigationLabelMode,
    fullWidth: Boolean,
    onClick: () -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    val label = tab.label()
    Column(
        modifier = (if (fullWidth) Modifier.weight(1f) else Modifier)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .padding(horizontal = tokens.spacing.md, vertical = tokens.spacing.sm)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.xxs),
    ) {
        Icon(
            imageVector = tab.icon(),
            contentDescription = if (labelMode == NavigationLabelMode.NONE) label else null,
            modifier = Modifier.height(tokens.imagery.uiIconSize),
        )
        if (labelMode != NavigationLabelMode.NONE) {
            Text(text = label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

private fun navItemLabel(
    labelMode: NavigationLabelMode,
    label: @Composable () -> Unit,
): (@Composable () -> Unit)? = when (labelMode) {
    NavigationLabelMode.NONE -> null
    NavigationLabelMode.ALL, NavigationLabelMode.SELECTED_ONLY -> label
}

private fun MainTab.icon(): ImageVector = when (this) {
    MainTab.HOME -> Icons.Filled.Home
    MainTab.LIBRARY -> Icons.AutoMirrored.Filled.List
    MainTab.SEARCH -> Icons.Filled.Search
    MainTab.SETTINGS -> Icons.Filled.Settings
}

@Composable
internal fun ShellNavHost(
    navController: NavHostController,
    startRoute: String,
    hasProvider: Boolean,
    settingsViewModel: ShellSettingsViewModel,
    providerSetupViewModel: ProviderSetupViewModel,
    browseViewModel: LibraryBrowseViewModel,
    detailViewModelProvider: @Composable () -> DetailViewModel = { hiltViewModel() },
    nowPlayingViewModelProvider: @Composable () -> NowPlayingViewModel = { hiltViewModel() },
    queueViewModelProvider: @Composable () -> QueueViewModel = { hiltViewModel() },
    historyViewModelProvider: @Composable () -> HistoryViewModel = { hiltViewModel() },
    downloadsViewModelProvider: @Composable () -> DownloadsViewModel = { hiltViewModel() },
    libraryDownloadViewModelProvider: @Composable () -> LibraryDownloadActionsViewModel? = { null },
    // Destination-scoped on purpose: the step resolves the provider row in init,
    // so it must be created when the route opens, never at app launch.
    syncStepViewModelProvider: @Composable () -> LibrarySyncStepViewModel = { hiltViewModel() },
    // The editor ViewModel is scoped to the outer `styleEditor` back stack entry so
    // the hub and every nested area sub-screen share one session (D-114 Q1 back
    // chain); a direct deep link to an area route falls back to its own entry.
    styleEditorViewModelProvider: @Composable () -> StyleEditorViewModel = {
        defaultStyleEditorViewModel(navController)
    },
    onPreviewNowPlaying: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // Player surfaces are bottom takeovers (D-19): slide up on push, down on
    // pop. `MotionTokens.durationScale` multiplies every duration (0 = snap).
    val routeMotion = OmnisonicTheme.tokens.motion
    val routeDurationMs =
        (routeMotion.nowPlayingRoute.durationMs * routeMotion.durationScale).roundToInt()
    val routeEasing = routeMotion.easingProfile.toEasing()
    val slideSpec = tween<IntOffset>(durationMillis = routeDurationMs, easing = routeEasing)
    val fadeSpec = tween<Float>(durationMillis = routeDurationMs, easing = routeEasing)

    NavHost(
        navController = navController,
        startDestination = startRoute,
        modifier = modifier,
    ) {
        composable(ShellRoutes.HOME) {
            TabRouteSlot()
        }
        composable(ShellRoutes.LIBRARY) {
            TabRouteSlot()
        }
        composable(
            ShellRoutes.SECTION,
            arguments = listOf(navArgument(ShellRoutes.ARG_SECTION) { type = NavType.StringType }),
        ) { entry ->
            val section = LibrarySection.fromId(
                entry.arguments?.getString(ShellRoutes.ARG_SECTION).orEmpty(),
            )
            if (section == null) {
                PlaceholderPane(MainTab.LIBRARY.label())
            } else {
                LibrarySectionRoute(
                    section = section,
                    viewModel = browseViewModel,
                    onOpenAlbum = { id -> navController.navigateTo(ShellRoutes.album(id)) },
                    onOpenArtist = { id -> navController.navigateTo(ShellRoutes.artist(id)) },
                    onOpenGenre = { id -> navController.navigateTo(ShellRoutes.genre(id)) },
                    onOpenPlaylist = { id -> navController.navigateTo(ShellRoutes.playlist(id)) },
                )
            }
        }
        composable(ShellRoutes.SEARCH) {
            TabRouteSlot()
        }
        composable(ShellRoutes.SETTINGS) {
            TabRouteSlot()
        }
        composable(ShellRoutes.PROVIDER_SETUP) {
            val firstRun = navController.previousBackStackEntry == null
            ProviderSetupRoute(
                viewModel = providerSetupViewModel,
                onComplete = {
                    navController.navigate(
                        if (firstRun) ShellRoutes.LIBRARY_SYNC else ShellRoutes.HOME,
                    ) {
                        popUpTo(ShellRoutes.PROVIDER_SETUP) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onCancel = if (firstRun) {
                    null
                } else {
                    { navController.popBackStack() }
                },
            )
        }
        composable(ShellRoutes.LIBRARY_SYNC) {
            LibrarySyncStepRoute(
                viewModel = syncStepViewModelProvider(),
                onComplete = {
                    navController.navigate(ShellRoutes.HOME) {
                        popUpTo(ShellRoutes.LIBRARY_SYNC) { inclusive = true }
                        launchSingleTop = true
                    }
                },
            )
        }
        composable(
            ShellRoutes.ALBUM,
            arguments = listOf(navArgument(ShellRoutes.ARG_ALBUM_ID) { type = NavType.LongType }),
        ) { entry ->
            AlbumDetailRoute(
                viewModel = detailViewModelProvider(),
                albumId = entry.arguments?.getLong(ShellRoutes.ARG_ALBUM_ID) ?: 0L,
                onBack = { navController.popBackStack() },
                downloadViewModel = libraryDownloadViewModelProvider(),
            )
        }
        composable(
            ShellRoutes.ARTIST,
            arguments = listOf(navArgument(ShellRoutes.ARG_ARTIST_ID) { type = NavType.LongType }),
        ) { entry ->
            ArtistDetailRoute(
                viewModel = detailViewModelProvider(),
                artistId = entry.arguments?.getLong(ShellRoutes.ARG_ARTIST_ID) ?: 0L,
                onOpenAlbum = { id -> navController.navigateTo(ShellRoutes.album(id)) },
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            ShellRoutes.GENRE,
            arguments = listOf(navArgument(ShellRoutes.ARG_GENRE_ID) { type = NavType.LongType }),
        ) { entry ->
            GenreDetailRoute(
                viewModel = detailViewModelProvider(),
                genreId = entry.arguments?.getLong(ShellRoutes.ARG_GENRE_ID) ?: 0L,
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            ShellRoutes.PLAYLIST,
            arguments = listOf(navArgument(ShellRoutes.ARG_PLAYLIST_ID) { type = NavType.LongType }),
        ) { entry ->
            PlaylistDetailRoute(
                viewModel = detailViewModelProvider(),
                playlistId = entry.arguments?.getLong(ShellRoutes.ARG_PLAYLIST_ID) ?: 0L,
                onBack = { navController.popBackStack() },
                downloadViewModel = libraryDownloadViewModelProvider(),
            )
        }
        composable(
            ShellRoutes.NOW_PLAYING,
            enterTransition = { slideInVertically(slideSpec) { it } + fadeIn(fadeSpec) },
            popExitTransition = { slideOutVertically(slideSpec) { it } + fadeOut(fadeSpec) },
        ) {
            NowPlayingRoute(
                viewModel = nowPlayingViewModelProvider(),
                onCollapse = { navController.popBackStack() },
                onOpenQueue = { navController.navigateTo(ShellRoutes.QUEUE) },
                onOpenLibrary = { navController.navigateTo(ShellRoutes.LIBRARY) },
            )
        }
        composable(
            ShellRoutes.QUEUE,
            enterTransition = { slideInVertically(slideSpec) { it } + fadeIn(fadeSpec) },
            popExitTransition = { slideOutVertically(slideSpec) { it } + fadeOut(fadeSpec) },
        ) {
            QueueRoute(
                viewModel = queueViewModelProvider(),
                onBack = { navController.popBackStack() },
                onOpenLibrary = { navController.navigateTo(ShellRoutes.LIBRARY) },
            )
        }
        composable(ShellRoutes.HISTORY) {
            HistoryRoute(viewModel = historyViewModelProvider())
        }
        composable(ShellRoutes.DOWNLOADS) {
            DownloadsRoute(
                viewModel = downloadsViewModelProvider(),
                onBack = { navController.popBackStack() },
            )
        }
        composable(ShellRoutes.STYLE_EDITOR) {
            StyleEditorHubRoute(
                viewModel = styleEditorViewModelProvider(),
                onOpenArea = { area -> navController.navigate(ShellRoutes.styleEditorArea(area.id)) },
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            ShellRoutes.STYLE_EDITOR_AREA,
            arguments = listOf(navArgument(ShellRoutes.ARG_AREA) { type = NavType.StringType }),
        ) { entry ->
            val area = StyleEditorArea.fromId(entry.arguments?.getString(ShellRoutes.ARG_AREA).orEmpty())
            if (area == null) {
                PlaceholderPane(stringResource(R.string.settings_style_editor))
            } else {
                val editorViewModel = styleEditorViewModelProvider()
                val stylesState by editorViewModel.stylesState.collectAsStateWithLifecycle()
                val appearanceState by editorViewModel.appearanceState.collectAsStateWithLifecycle()
                val backgroundState by editorViewModel.backgroundState.collectAsStateWithLifecycle()
                val nowPlayingState by editorViewModel.nowPlayingState.collectAsStateWithLifecycle()
                val compactState by editorViewModel.compactState.collectAsStateWithLifecycle()
                val homeState by editorViewModel.homeState.collectAsStateWithLifecycle()
                val libraryState by editorViewModel.libraryState.collectAsStateWithLifecycle()
                val navigationState by editorViewModel.navigationState.collectAsStateWithLifecycle()
                val importExportState by editorViewModel.importExportState.collectAsStateWithLifecycle()
                val advancedState by editorViewModel.advancedState.collectAsStateWithLifecycle()
                val importExportContext = LocalContext.current
                StyleEditorAreaRoute(
                    area = area,
                    onBack = { navController.popBackStack() },
                    stylesState = stylesState,
                    onPickStyle = editorViewModel::pick,
                    onDuplicateStyle = editorViewModel::duplicate,
                    onBeginRenameStyle = editorViewModel::beginRename,
                    onRenameDraftChange = editorViewModel::updateRenameDraft,
                    onConfirmRename = editorViewModel::confirmRename,
                    onCancelRename = editorViewModel::cancelRename,
                    onBeginDeleteStyle = editorViewModel::beginDelete,
                    onResetDamagedStyle = editorViewModel::beginResetDamaged,
                    onExportRawStyle = editorViewModel::exportRaw,
                    onDismissRawExport = editorViewModel::dismissRawExport,
                    onConfirmLifecycle = editorViewModel::confirm,
                    onCancelConfirm = editorViewModel::cancelConfirm,
                    onPreviewHome = {
                        navController.navigateTo(ShellRoutes.styleEditorPreview(StyleEditorArea.HOME.id))
                    },
                    onPreviewLibrary = {
                        navController.navigateTo(ShellRoutes.styleEditorPreview(StyleEditorArea.LIBRARY.id))
                    },
                    onPreviewNowPlaying = onPreviewNowPlaying,
                    homeState = homeState,
                    onMoveHomeSection = editorViewModel::moveHomeSection,
                    onSetHomeSectionVisible = editorViewModel::setHomeSectionVisible,
                    libraryState = libraryState,
                    onStepLibraryColumns = editorViewModel::stepLibraryColumns,
                    onStepLibrarySpacing = editorViewModel::stepLibrarySpacing,
                    onSetHeaderThumbnail = editorViewModel::setHeaderThumbnail,
                    onSetLibraryCollapsed = editorViewModel::setLibraryCollapsed,
                    onSetLibraryShowItemCount = editorViewModel::setLibraryShowItemCount,
                    onSetLibrarySongInfo = editorViewModel::setLibrarySongInfo,
                    onResetLibraryField = editorViewModel::resetLibraryField,
                    onResetLibrary = editorViewModel::resetLibraryScreen,
                    navigationState = navigationState,
                    navigationCallbacks = StyleEditorNavigationCallbacks(
                        onMoveTab = editorViewModel::moveNavigationTab,
                        onSetTabVisible = editorViewModel::setNavigationTabVisible,
                        onSetType = editorViewModel::setNavigationType,
                        onSetInverted = editorViewModel::setNavigationInverted,
                        onSetTransparency = editorViewModel::setNavigationTransparency,
                        onSetFloatingEnabled = editorViewModel::setFloatingBarEnabled,
                        onSetFloatingFullWidth = editorViewModel::setFloatingBarFullWidth,
                        onSetFloatingPadding = editorViewModel::setFloatingBarHorizontalPadding,
                        onSetStatusEnabled = editorViewModel::setStatusBarProtectionEnabled,
                        onSetStatusTransparency = editorViewModel::setStatusBarTransparency,
                        onSetNavigationEnabled = editorViewModel::setNavigationBarProtectionEnabled,
                        onSetNavigationTransparency = editorViewModel::setNavigationBarTransparency,
                        onSetHomeSettingsShortcut = editorViewModel::setHomeSettingsShortcut,
                        onSetLibrarySettingsShortcut = editorViewModel::setLibrarySettingsShortcut,
                        onResetField = editorViewModel::resetNavigationField,
                        onResetTabs = editorViewModel::resetNavigationTabs,
                        onResetNavigation = editorViewModel::resetNavigationScreen,
                        onDismissHideSettingsWarning =
                            editorViewModel::dismissHideSettingsWarning,
                    ),
                    appearanceState = appearanceState,
                    onSetColorSource = editorViewModel::setColorSource,
                    onSetSeedColor = editorViewModel::setSeedColor,
                    onSetColorPalette = editorViewModel::setColorPalette,
                    onSetColorContrast = editorViewModel::setColorContrast,
                    onSetCornerScale = editorViewModel::setCornerScale,
                    onSetFontFamily = editorViewModel::setFontFamily,
                    onSetEffectsQuality = editorViewModel::setEffectsQuality,
                    onResetAppearanceField = editorViewModel::resetAppearanceField,
                    onResetAppearanceScreen = editorViewModel::resetAppearanceScreen,
                    backgroundState = backgroundState,
                    onSetBackgroundPreset = editorViewModel::setBackgroundPreset,
                    onSetLegibilityShield = editorViewModel::setLegibilityShield,
                    onResetBackground = editorViewModel::resetBackground,
                    onResetBackgroundTo = editorViewModel::resetBackgroundTo,
                    nowPlayingState = nowPlayingState,
                    compactState = compactState,
                    compactCallbacks = StyleEditorCompactCallbacks(
                        onSetSize = editorViewModel::setCompactSize,
                        onStepMargin = editorViewModel::stepCompactMargin,
                        onStepCornerRadius = editorViewModel::stepCompactCornerRadius,
                        onSetLeftHanded = editorViewModel::setCompactLeftHanded,
                        onSetThumbnailShape = editorViewModel::setCompactThumbnailShape,
                        onStepThumbnailCorner = editorViewModel::stepCompactThumbnailCorner,
                        onSetThumbnailClickToggle = editorViewModel::setCompactThumbnailClickToggle,
                        onSetThumbnailShowPause = editorViewModel::setCompactThumbnailShowPause,
                        onSetThumbnailRotation = editorViewModel::setCompactThumbnailRotation,
                        onSetButtonColorRole = editorViewModel::setCompactButtonColorRole,
                        onSetButtonColorHex = editorViewModel::setCompactButtonColorHex,
                        onSetProgressColorRole = editorViewModel::setCompactProgressColorRole,
                        onSetProgressColorHex = editorViewModel::setCompactProgressColorHex,
                        onSetProgressInvert = editorViewModel::setCompactProgressInvert,
                        onStepSeekBack = editorViewModel::stepCompactSeekBack,
                        onStepSeekForward = editorViewModel::stepCompactSeekForward,
                        onResetField = editorViewModel::resetCompactField,
                    ),
                    onSelectNowPlayingSurface = editorViewModel::selectNowPlayingSurface,
                    onMoveNowPlayingBlock = editorViewModel::moveNowPlayingBlock,
                    onSetNowPlayingBlockVisible = editorViewModel::setNowPlayingBlockVisible,
                    onInsertNowPlayingBlock = editorViewModel::insertNowPlayingBlock,
                    onResetNowPlayingBlock = editorViewModel::resetNowPlayingBlock,
                    onResetNowPlayingButton = editorViewModel::resetNowPlayingButton,
                    onResetNowPlayingScreen = editorViewModel::resetNowPlayingScreen,
                    onSetShowRemainingTime = editorViewModel::setShowRemainingTime,
                    onResetShowRemainingTime = editorViewModel::resetShowRemainingTime,
                    onInsertNowPlayingPlaceholder = { slot, caret, placeholder ->
                        editorViewModel.insertTemplatePlaceholder(
                            nowPlayingState.surface,
                            slot,
                            caret,
                            placeholder,
                        )
                    },
                    advancedState = advancedState,
                    importExportState = importExportState,
                    importExportCallbacks = StyleEditorImportExportCallbacks(
                        onImportDocument = { uri ->
                            editorViewModel.importStyle(
                                SafStyleImportSource(importExportContext.contentResolver, uri),
                            )
                        },
                        onSaveDocument = { uri ->
                            editorViewModel.saveStyleExport(
                                SafBackupDocumentSink(importExportContext.contentResolver, uri),
                            )
                        },
                        onShare = {
                            editorViewModel.shareStyleExport { export ->
                                importExportContext.startActivity(
                                    StyleExportShare.intent(
                                        context = importExportContext,
                                        styleId = export.styleId,
                                        fileName = export.fileName,
                                        text = export.text,
                                    ),
                                )
                            }
                        },
                        onUseImported = editorViewModel::useImportedStyle,
                        onDismissReport = editorViewModel::dismissImportReport,
                        onDismissFailure = editorViewModel::dismissImportFailure,
                        onDismissExport = editorViewModel::dismissExportNotice,
                    ),
                )
            }
        }
        composable(
            ShellRoutes.STYLE_EDITOR_PREVIEW,
            arguments = listOf(navArgument(ShellRoutes.ARG_AREA) { type = NavType.StringType }),
        ) { entry ->
            // D-109: a dedicated non-destructive route over the editor, never a
            // tab selection that would pop the `styleEditor` session off the stack.
            when (StyleEditorArea.fromId(entry.arguments?.getString(ShellRoutes.ARG_AREA).orEmpty())) {
                StyleEditorArea.HOME -> HomePlaceholder(
                    hasProvider = hasProvider,
                    onSetup = { navController.navigateTo(ShellRoutes.PROVIDER_SETUP) },
                )

                StyleEditorArea.LIBRARY -> LibraryHubScreen(
                    onOpenSection = { section -> navController.navigateTo(ShellRoutes.section(section.id)) },
                    onOpenHistory = { navController.navigateTo(ShellRoutes.HISTORY) },
                )

                else -> PlaceholderPane(stringResource(R.string.settings_style_editor))
            }
        }
    }
}

/**
 * Tab destinations render nothing: the route stays registered (§5 route
 * table, deep links, back stack) while the shell pager draws the tab screen
 * above the NavHost (task 2a pairing).
 */
@Composable
private fun TabRouteSlot() {
    Box(modifier = Modifier.fillMaxSize())
}

private fun NavHostController.navigateTo(route: String) {
    navigate(route) { launchSingleTop = true }
}

/**
 * The editor ViewModel scoped to the outer `styleEditor` back stack entry, so
 * the hub and every nested area sub-screen share one session (D-114 Q1);
 * a deep link straight to an area route falls back to its own entry.
 */
@Composable
private fun defaultStyleEditorViewModel(navController: NavHostController): StyleEditorViewModel =
    navController.runCatching { getBackStackEntry(ShellRoutes.STYLE_EDITOR) }.getOrNull()
        ?.let { hiltViewModel(it) }
        ?: hiltViewModel()
