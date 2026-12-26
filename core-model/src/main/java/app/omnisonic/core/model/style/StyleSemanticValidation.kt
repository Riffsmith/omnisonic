package app.omnisonic.core.model.style

/**
 * D-90 (RQ-10 = A) semantic validation, run at decode time so write, import
 * and restore — which all re-decode — inherit it. In each compact composition
 * and each expanded orientation, at least one visible CONTROLS block must
 * contain a visible PLAY_PAUSE slot; otherwise the document rejects as a whole
 * and the previous style stays active.
 */
/**
 * The same D-23/D-89/D-90 rules decode and write enforce, exposed read-only so
 * an editor can decide whether a prospective document may be offered before it
 * builds a command. Empty means the document would decode.
 */
fun StyleDocument.nowPlayingSemanticIssues(): List<StyleIssue> {
    val issues = StyleIssues()
    issues.validateNowPlayingSemantics(nowPlaying)
    return issues.errors
}

/** Navigation reachability rules shared by decode, write and editor pre-checks. */
fun StyleDocument.navigationSemanticIssues(): List<StyleIssue> {
    val issues = StyleIssues()
    issues.validateNavigationSemantics(navigation)
    return issues.errors
}

internal const val PORTRAIT_RAIL_MESSAGE: String = "Rail is only available in landscape"

internal fun StyleIssues.validateNavigationSemantics(navigation: StyleNavigation) {
    if (navigation.type.portrait == NavigationType.NAVIGATION_RAIL) {
        error("navigation.type.portrait", PORTRAIT_RAIL_MESSAGE)
    }
    if (navigation.tabs.isEmpty()) return
    val visibleTab = navigation.tabs.filter { it.visible }.map { it.tab }.toSet()
    if (NavTab.HOME !in visibleTab && NavTab.LIBRARY !in visibleTab) {
        error("navigation.tabs", "at least one of HOME or LIBRARY must be visible")
    }
    val settingsVisible = NavTab.SETTINGS in visibleTab
    val shortcutReachable =
        (navigation.settingsShortcut.home && NavTab.HOME in visibleTab) ||
            (navigation.settingsShortcut.library && NavTab.LIBRARY in visibleTab)
    if (!settingsVisible && !shortcutReachable) {
        error(
            "navigation.tabs",
            "Settings must stay reachable; keep the Settings tab visible or enable a " +
                "Settings shortcut on a visible Home or Library screen",
        )
    }
}

internal const val COMPACT_TOP_BAR_MESSAGE: String =
    "the compact player has no independent fixed top bar; edit the compact text blocks instead"

internal fun StyleIssues.validateNowPlayingSemantics(nowPlaying: StyleNowPlaying) {
    validatePlayerSemantics(
        "nowPlaying.compact",
        nowPlaying.compact.blocks,
        nowPlaying.compact.buttons,
        compact = true,
        topBar = nowPlaying.compact.topBar,
        progress = nowPlaying.compact.progress,
    )
    validatePlayerSemantics(
        "nowPlaying.expanded.portrait",
        nowPlaying.expanded.portrait.blocks,
        nowPlaying.expanded.portrait.buttons,
    )
    validatePlayerSemantics(
        "nowPlaying.expanded.landscape",
        nowPlaying.expanded.landscape.blocks,
        nowPlaying.expanded.landscape.buttons,
    )
}

private fun StyleIssues.validatePlayerSemantics(
    path: String,
    blocks: List<NowPlayingBlock>,
    buttons: List<StyleControlButton>,
    compact: Boolean = false,
    topBar: StyleTopBar? = null,
    progress: StyleProgress? = null,
) {
    val buttonsPath = stylePath(path, "buttons")
    // D-23: a Lyrics action only exists while an art/lyrics host can show its
    // result — a visible ARTWORK block for the surface and a visible LYRICS
    // block for the pane. Compact has no art/lyrics host at all (T8A-02/03).
    val hasLyricsHost = !compact &&
        blocks.any { it.kind == NowPlayingBlockKind.ARTWORK && it.visible } &&
        blocks.any { it.kind == NowPlayingBlockKind.LYRICS && it.visible }
    val firstIndexOfAction = mutableMapOf<PlayerAction, Int>()
    buttons.forEachIndexed { index, button ->
        val actionPath = stylePath(styleIndexPath(buttonsPath, index), "action")
        if (!PlayerActionRegistry.isSupported(button.action)) {
            error(actionPath, "action '${button.action.name}' is not supported (D-89)")
        }
        if (button.action == PlayerAction.OPEN_LYRICS && !hasLyricsHost) {
            error(
                actionPath,
                "action 'OPEN_LYRICS' has no art/lyrics host in this composition; " +
                    "it needs a visible ARTWORK and LYRICS block (D-23)",
            )
        }
        if (button.action != PlayerAction.NONE) {
            val first = firstIndexOfAction.putIfAbsent(button.action, index)
            if (first != null) {
                error(
                    actionPath,
                    "duplicate action '${button.action.name}'; " +
                        "each non-NONE action appears at most once (first at [$first])",
                )
            }
        }
    }
    // TODO 8a T8A-02: the compact bar is one row and has no independent fixed
    // top bar; its TITLE/SUBTITLE blocks are its only text surface. A stored
    // custom compact top bar is dropped by the decoder (legacy migration), and
    // an in-memory compact top bar that differs from the default rejects here
    // so the writer and editor cannot persist an invisible value. Expanded
    // keeps its fixed top bar.
    if (compact && topBar != null && topBar != StyleTopBar()) {
        error(stylePath(path, "topBar"), COMPACT_TOP_BAR_MESSAGE)
    }
    // TODO 8a T8A-03: the compact bar has no secondary action row or art/lyrics
    // host, so QUEUE/LYRICS would persist as actions with no consumer. The
    // editor stops offering them and a stored document that carries one rejects
    // before it can be written.
    if (compact) {
        blocks.filter { it.kind == NowPlayingBlockKind.QUEUE || it.kind == NowPlayingBlockKind.LYRICS }
            .forEach { block ->
                error(
                    stylePath(path, "blocks"),
                    "block kind '${block.kind.name}' is not supported in the compact player; " +
                        "it has no secondary action row",
                )
            }
        // TODO 8d T8D-02: the one-row bar paints a bottom-docked hairline and
        // has no room for time labels. Accepting a slider or a remaining-time
        // label would persist a value the compact renderer never paints.
        if (progress != null) {
            if (progress.appearance != ProgressAppearance.HAIRLINE) {
                error(
                    stylePath(path, "progress.appearance"),
                    "the compact player renders a hairline only; " +
                        "appearance '${progress.appearance.name}' is not supported",
                )
            }
            if (progress.showRemainingTime) {
                error(
                    stylePath(path, "progress.showRemainingTime"),
                    "the compact player has no time labels; showRemainingTime must be false",
                )
            }
        }
    }
    if (blocks.none { it.kind == NowPlayingBlockKind.CONTROLS && it.visible }) {
        error(
            stylePath(path, "blocks"),
            "requires a visible CONTROLS block so play/pause stays reachable (D-90)",
        )
    }
    if (buttons.none { it.action == PlayerAction.PLAY_PAUSE }) {
        error(
            stylePath(path, "buttons"),
            "requires a PLAY_PAUSE slot in the visible CONTROLS block (D-90)",
        )
    }
}
