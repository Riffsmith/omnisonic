package app.omnisonic.feature.library.ui

import android.content.res.Configuration
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.ProgressAppearance
import app.omnisonic.core.model.style.StyleTemplateValues
import app.omnisonic.core.model.style.TextAlignment
import app.omnisonic.feature.library.R
import app.omnisonic.feature.library.nowplaying.LyricsUiState
import app.omnisonic.feature.library.nowplaying.NowPlayingPane
import app.omnisonic.feature.library.nowplaying.NowPlayingUiState
import app.omnisonic.feature.library.nowplaying.NowPlayingViewModel
import app.omnisonic.feature.library.nowplaying.DEFAULT_SEEK_STEP_MS
import app.omnisonic.feature.library.nowplaying.PlayerActionCommands
import app.omnisonic.feature.library.player.PlayerSheetVelocity
import app.omnisonic.playback.api.queue.RepeatMode
import app.omnisonic.style.BackdropSurface
import app.omnisonic.style.GestureTwin
import app.omnisonic.style.requiresArt
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.ResolvedPlayerText
import app.omnisonic.style.ResolvedProgress
import app.omnisonic.style.ResolvedSecondaryAction
import app.omnisonic.style.ResolvedTextBlock
import app.omnisonic.style.gestureTwins
import app.omnisonic.style.resolveText
import app.omnisonic.style.toEasing
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Live vertical drag callbacks for the player sheet the screen sits in
 * (ui/player-sheet.md). Delta and velocity are pixels, Compose-signed: an
 * upward drag is negative. When a host supplies them the screen no longer
 * decides the up/down actions itself — the sheet settles on release — so the
 * screen can be pulled by the finger instead of playing a fixed transition.
 */
data class PlayerSheetDrag(
    val onDrag: (deltaYPx: Float) -> Unit,
    val onRelease: (velocityYPx: Float) -> Unit,
)

@Composable
fun NowPlayingRoute(
    viewModel: NowPlayingViewModel,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLibrary: () -> Unit,
    sheetDrag: PlayerSheetDrag? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pane by viewModel.pane.collectAsStateWithLifecycle()
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val albumTitle by viewModel.albumTitle.collectAsStateWithLifecycle()
    val tokens = OmnisonicTheme.tokens
    val seek = tokens.nowPlaying.compact.compactChrome?.seek
    val seekBackMs = seek?.backMs ?: DEFAULT_SEEK_STEP_MS
    val seekForwardMs = seek?.forwardMs ?: DEFAULT_SEEK_STEP_MS
    val commands = remember(viewModel, onOpenQueue, seekBackMs, seekForwardMs) {
        PlayerActionCommands(
            viewModel = viewModel,
            openQueue = onOpenQueue,
            openLyrics = viewModel::togglePane,
            seekBackMs = seekBackMs,
            seekForwardMs = seekForwardMs,
        )
    }
    val isLandscape =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val player = if (isLandscape) {
        tokens.nowPlaying.expanded.landscape
    } else {
        tokens.nowPlaying.expanded.portrait
    }
    // The sheet's pull-up gesture only exists while its visible twin (the
    // secondary QUEUE action) exists (TODO 8f1): with the queue block hidden the
    // screen hands the host a drag that ignores upward motion, so the gesture
    // cannot open a destination the styled surface does not show.
    val queueGestureEnabled = player.secondaryActions.any {
        it.action == PlayerAction.OPEN_QUEUE
    } || player.buttons.any { it.action == PlayerAction.OPEN_QUEUE }
    val effectiveDrag = remember(sheetDrag, queueGestureEnabled) {
        when {
            sheetDrag == null || queueGestureEnabled -> sheetDrag
            else -> PlayerSheetDrag(
                onDrag = { delta -> sheetDrag.onDrag(if (delta > 0f) delta else 0f) },
                onRelease = { velocity -> sheetDrag.onRelease(if (velocity > 0f) velocity else 0f) },
            )
        }
    }
    NowPlayingScreen(
        state = state,
        onTogglePlayPause = viewModel::togglePlayPause,
        onNext = viewModel::next,
        onPrevious = viewModel::previous,
        onSeek = viewModel::seekTo,
        onToggleShuffle = viewModel::toggleShuffle,
        onCycleRepeat = viewModel::cycleRepeat,
        onCollapse = onCollapse,
        onOpenQueue = onOpenQueue,
        onOpenLibrary = onOpenLibrary,
        sheetDrag = effectiveDrag,
        pane = pane,
        onTogglePane = viewModel::togglePane,
        lyrics = lyrics,
        albumTitle = albumTitle,
        onAction = commands::dispatch,
    )
}

/**
 * Expanded now-playing layout (UI_SPEC.md §3.8) rendered from resolved data
 * only (TODO 8f1). State arrives exclusively through [NowPlayingUiState]; the
 * composition — the fixed top bar, the ordered visible blocks, the secondary
 * action row and the ordered control slots — arrives through
 * `StyleTokens.nowPlaying.expanded`. This composable never sees a style
 * document and never reorders, hides or invents a block.
 *
 * Every art gesture registers a button twin (UI_SPEC.md §1.3): tap ↔
 * play/pause, horizontal drag ↔ next (right-to-left) / previous
 * (left-to-right), drag up ↔ queue button, drag down ↔ collapse button. The
 * twins exist only while their visible affordances do: no ARTWORK block means
 * no art gesture surface, and a hidden QUEUE block means no pull-up path.
 *
 * The art block is also the lyrics pane's home (D-23): the resolved pane swaps
 * its content between cover and lyrics with the `artCrossfade` token, the
 * secondary row's lyrics action is the visible toggle, and a hidden LYRICS
 * block forces the shown pane back to the cover without touching the saved
 * pane state.
 *
 * Vertical drags belong to the player sheet ([sheetDrag]): any vertical drag
 * on this surface moves the sheet with the finger. Without a host (goldens,
 * previews) the same gesture falls back to the threshold actions.
 */
@Composable
fun NowPlayingScreen(
    state: NowPlayingUiState,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLibrary: () -> Unit,
    sheetDrag: PlayerSheetDrag? = null,
    pane: NowPlayingPane = NowPlayingPane.COVER,
    onTogglePane: () -> Unit = {},
    lyrics: LyricsUiState = LyricsUiState(),
    albumTitle: String? = null,
    onAction: ((PlayerAction) -> Unit)? = null,
    backdropArtSource: BackdropArtSource = CoilBackdropArtSource,
    backdropArtDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO,
    // D-120: the host is edge-to-edge so the backdrop paints to every window
    // edge. Interactive content keeps the safe-drawing inset itself, in both hosts.
    contentInsets: WindowInsets = WindowInsets.safeDrawing,
) {
    val tokens = OmnisonicTheme.tokens
    val seek = tokens.nowPlaying.compact.compactChrome?.seek
    val seekBackMs = seek?.backMs ?: DEFAULT_SEEK_STEP_MS
    val seekForwardMs = seek?.forwardMs ?: DEFAULT_SEEK_STEP_MS
    val dispatchAction: (PlayerAction) -> Unit = onAction ?: { action ->
        previewPlayerAction(
            action = action,
            state = state,
            onTogglePlayPause = onTogglePlayPause,
            onNext = onNext,
            onPrevious = onPrevious,
            onSeek = onSeek,
            onToggleShuffle = onToggleShuffle,
            onCycleRepeat = onCycleRepeat,
            onOpenQueue = onOpenQueue,
            onTogglePane = onTogglePane,
            seekBackMs = seekBackMs,
            seekForwardMs = seekForwardMs,
        )
    }
    val isLandscape =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val player = if (isLandscape) {
        tokens.nowPlaying.expanded.landscape
    } else {
        tokens.nowPlaying.expanded.portrait
    }
    val text = player.resolveText(
        StyleTemplateValues(
            title = state.entry?.title,
            artist = state.entry?.artistName,
            album = albumTitle,
        ),
    )
    val model = nowPlayingRenderModel(player, pane)
    val dragThresholdPx = with(LocalDensity.current) { tokens.spacing.xxl.toPx() }
    // T8E1-101: only stacks that paint or tint with the cover fetch it.
    val backdropStack = tokens.effects.backdropStack
    val backdropArt = rememberBackdropArt(
        cover = state.entry?.cover?.takeIf { backdropStack.requiresArt() },
        ioDispatcher = backdropArtDispatcher,
        source = backdropArtSource,
    )
    BackdropSurface(
        modifier = Modifier.fillMaxSize(),
        stack = backdropStack,
        artColor = backdropArt.color,
        artBitmap = backdropArt.bitmap,
        artLuminanceBound = backdropArt.luminanceUpperBound,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .playerSheetDrag(
                    thresholdPx = dragThresholdPx,
                    sheetDrag = sheetDrag,
                    queueSwipeEnabled = model.sheetQueueGestureEnabled,
                    onOpenQueue = onOpenQueue,
                    onCollapse = onCollapse,
                ),
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            if (state.isEmpty) {
                NowPlayingEmpty(
                    onOpenLibrary = onOpenLibrary,
                    modifier = Modifier.windowInsetsPadding(contentInsets),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(contentInsets)
                        .padding(horizontal = tokens.layout.pagePadding),
                ) {
                    TopBar(onCollapse = onCollapse, text = text)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        model.contentBlocks.forEach { kind ->
                            when (kind) {
                                NowPlayingBlockKind.ARTWORK -> {
                                    ArtHost(
                                        state = state,
                                        pane = model.effectivePane,
                                        lyrics = lyrics,
                                        onTogglePlayPause = onTogglePlayPause,
                                        onNext = onNext,
                                        onPrevious = onPrevious,
                                        onCollapse = onCollapse,
                                        onOpenQueue = onOpenQueue,
                                        previousEnabled = model.artPreviousEnabled,
                                        nextEnabled = model.artNextEnabled,
                                        queueEnabled = model.artQueueEnabled,
                                    )
                                    Spacer(Modifier.height(tokens.spacing.lg))
                                }

                                NowPlayingBlockKind.TITLE -> ResolvedText(
                                    block = text.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )

                                NowPlayingBlockKind.SUBTITLE -> ResolvedText(
                                    block = text.subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = tokens.spacing.xs),
                                )

                                NowPlayingBlockKind.PROGRESS,
                                NowPlayingBlockKind.CONTROLS,
                                NowPlayingBlockKind.QUEUE,
                                NowPlayingBlockKind.LYRICS,
                                -> Unit
                            }
                        }
                    }
                    model.bottomBlocks.forEach { kind ->
                        when (kind) {
                            NowPlayingBlockKind.PROGRESS -> SeekRow(
                                state = state,
                                progress = player.progress,
                                onSeek = onSeek,
                            )

                            NowPlayingBlockKind.CONTROLS -> NowPlayingButtonSlots(
                                buttons = model.buttons,
                                onAction = dispatchAction,
                                isPlaying = state.isPlaying,
                                shuffleEnabled = state.shuffleEnabled,
                                repeatMode = state.repeatMode,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = tokens.spacing.sm),
                                overflowActions = model.overflowActions,
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                seekBackSeconds = (seekBackMs / 1000L).toInt(),
                                seekForwardSeconds = (seekForwardMs / 1000L).toInt(),
                            )

                            else -> Unit
                        }
                    }
                    if (model.secondaryActions.isNotEmpty()) {
                        SecondaryRow(
                            actions = model.secondaryActions,
                            pane = model.effectivePane,
                            onAction = dispatchAction,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The fixed top bar (8a §1.2): resolved text outside the block list, so hiding
 * TITLE/SUBTITLE never moves it and it never reorders a block. Its default keeps
 * the shipped row geometry (`listRowMinHeight`, one start-aligned line each).
 */
@Composable
private fun TopBar(
    onCollapse: () -> Unit,
    text: ResolvedPlayerText,
) {
    val tokens = OmnisonicTheme.tokens
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = tokens.layout.listRowMinHeight),
    ) {
        IconButton(onClick = onCollapse) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = stringResource(R.string.now_playing_collapse),
            )
        }
        Spacer(Modifier.width(tokens.spacing.sm))
        Column(modifier = Modifier.weight(1f)) {
            ResolvedText(
                block = text.topBarTitle,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (text.topBarSubtitle.text.isNotEmpty()) {
                ResolvedText(
                    block = text.topBarSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ResolvedText(
    block: ResolvedTextBlock,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = block.text,
        style = style,
        color = color,
        textAlign = block.alignment.toTextAlign(),
        maxLines = block.maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth(),
    )
}

private fun TextAlignment.toTextAlign(): TextAlign = when (this) {
    TextAlignment.START -> TextAlign.Start
    TextAlignment.CENTER -> TextAlign.Center
    TextAlignment.END -> TextAlign.End
}

@Composable
private fun ArtHost(
    state: NowPlayingUiState,
    pane: NowPlayingPane,
    lyrics: LyricsUiState,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    queueEnabled: Boolean,
) {
    val tokens = OmnisonicTheme.tokens
    val crossfade = tokens.motion.artCrossfade
    Crossfade(
        targetState = pane,
        animationSpec = tween(
            durationMillis = (crossfade.durationMs * tokens.motion.durationScale).roundToInt(),
            easing = tokens.motion.easingProfile.toEasing(),
        ),
        label = "nowPlayingPane",
    ) { shownPane ->
        when (shownPane) {
            NowPlayingPane.COVER -> NowPlayingArt(
                state = state,
                onTogglePlayPause = onTogglePlayPause,
                onNext = onNext,
                onPrevious = onPrevious,
                onCollapse = onCollapse,
                onOpenQueue = onOpenQueue,
                previousEnabled = previousEnabled,
                nextEnabled = nextEnabled,
                queueEnabled = queueEnabled,
            )

            NowPlayingPane.LYRICS -> LyricsPane(lyrics)
        }
    }
}

@Composable
private fun NowPlayingArt(
    state: NowPlayingUiState,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    queueEnabled: Boolean,
) {
    val tokens = OmnisonicTheme.tokens
    val playPauseLabel = stringResource(R.string.now_playing_play_pause)
    val previousLabel = stringResource(R.string.now_playing_previous)
    val nextLabel = stringResource(R.string.now_playing_next)
    val queueLabel = stringResource(R.string.now_playing_queue)
    val collapseLabel = stringResource(R.string.now_playing_collapse)
    // D-90: a gesture never outlives its visible twin (TODO 8c T8C-03).
    // Play/pause and collapse stay while their fixed/backstop controls exist;
    // previous, next and queue follow the resolved visible action set.
    val twins = remember(
        playPauseLabel,
        previousLabel,
        nextLabel,
        queueLabel,
        collapseLabel,
        previousEnabled,
        nextEnabled,
        queueEnabled,
    ) {
        buildList {
            add(GestureTwin(GESTURE_ART_TAP, playPauseLabel, playPauseLabel))
            if (previousEnabled) add(GestureTwin(GESTURE_ART_PREVIOUS, previousLabel, previousLabel))
            if (nextEnabled) add(GestureTwin(GESTURE_ART_NEXT, nextLabel, nextLabel))
            if (queueEnabled) add(GestureTwin(GESTURE_ART_QUEUE, queueLabel, queueLabel))
            add(GestureTwin(GESTURE_ART_COLLAPSE, collapseLabel, collapseLabel))
        }
    }
    val performTwin: (String) -> Unit = { gestureId ->
        when (gestureId) {
            GESTURE_ART_TAP -> onTogglePlayPause()
            GESTURE_ART_PREVIOUS -> onPrevious()
            GESTURE_ART_NEXT -> onNext()
            GESTURE_ART_QUEUE -> onOpenQueue()
            GESTURE_ART_COLLAPSE -> onCollapse()
        }
    }
    val dragThresholdPx = with(LocalDensity.current) { tokens.spacing.xxl.toPx() }
    val maxNudgePx = with(LocalDensity.current) { tokens.spacing.xl.toPx() }
    val nudgeMotion = tokens.motion.nowPlayingExpand
    val nudgeSpec = remember(nudgeMotion) {
        spring<Float>(dampingRatio = nudgeMotion.dampingRatio, stiffness = nudgeMotion.stiffness)
    }
    var dragging by remember { mutableStateOf(false) }
    var nudgeTargetPx by remember { mutableFloatStateOf(0f) }
    val nudgePx by animateFloatAsState(
        targetValue = nudgeTargetPx,
        animationSpec = if (dragging) snap<Float>() else nudgeSpec,
        label = "artNudge",
    )
    Box(
        modifier = Modifier
            .size(tokens.imagery.nowPlayingArtSize)
            .gestureTwins(twins, performTwin)
            // Horizontal only: vertical drags belong to the player sheet.
            .pointerInput(previousEnabled, nextEnabled) {
                var dx = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        dx = 0f
                        dragging = true
                        nudgeTargetPx = 0f
                    },
                    onHorizontalDrag = { _, amount ->
                        dx += amount
                        nudgeTargetPx = dx.coerceIn(-maxNudgePx, maxNudgePx)
                    },
                    onDragEnd = {
                        dragging = false
                        nudgeTargetPx = 0f
                        if (abs(dx) >= dragThresholdPx) {
                            when {
                                dx < 0f && nextEnabled -> performTwin(GESTURE_ART_NEXT)
                                dx > 0f && previousEnabled -> performTwin(GESTURE_ART_PREVIOUS)
                            }
                        }
                    },
                    onDragCancel = {
                        dragging = false
                        nudgeTargetPx = 0f
                    },
                )
            }
            .semantics {
                contentDescription = playPauseLabel
                role = Role.Button
            }
            .clickable(onClick = onTogglePlayPause),
    ) {
        CoverImage(
            cover = state.entry?.cover,
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = nudgePx },
        )
    }
}

/**
 * The PROGRESS block composed from the resolved progress (TODO 8d/8f1): the
 * appearance is authoritative, so a SLIDER keeps the M3 slider and a HAIRLINE
 * draws the resolved height with the resolved track/active colours. Elapsed is
 * always shown; the remaining label follows `showRemainingTime`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekRow(
    state: NowPlayingUiState,
    progress: ResolvedProgress,
    onSeek: (Long) -> Unit,
) {
    val duration = state.durationMs ?: 0L
    val canSeek = duration > 0L
    // T8D-05: a scrub belongs to one queue item *and* one resolved appearance.
    // If the Slider leaves composition mid-drag its value must be discarded,
    // not left driving the hairline.
    var scrubMs by remember(state.entry?.queueItemId, progress.appearance) {
        mutableStateOf<Float?>(null)
    }
    LaunchedEffect(canSeek, progress.appearance) {
        if (!canSeek) scrubMs = null
    }
    val shownMs = scrubMs ?: state.positionMs.toFloat()
    // T8D-04: one bounded display position for the track and both labels, so an
    // over-duration or negative position can never print a value the visual
    // progress does not represent.
    val displayMs = if (duration > 0L) {
        shownMs.coerceIn(0f, duration.toFloat())
    } else {
        shownMs.coerceAtLeast(0f)
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        when (progress.appearance) {
            ProgressAppearance.SLIDER -> {
                val sliderColors = SliderDefaults.colors(
                    thumbColor = progress.activeColor,
                    activeTrackColor = progress.activeColor,
                    inactiveTrackColor = progress.trackColor,
                )
                Slider(
                    value = displayMs,
                    onValueChange = { if (canSeek) scrubMs = it },
                    onValueChangeFinished = {
                        scrubMs?.let { onSeek(it.toLong()) }
                        scrubMs = null
                    },
                    enabled = canSeek,
                    valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
                    colors = sliderColors,
                    // T8D-03: the resolved height is the track thickness. The
                    // 4 dp default is the stock M3 track, so the approved
                    // appearance is unchanged.
                    track = { sliderState ->
                        SliderDefaults.Track(
                            sliderState = sliderState,
                            modifier = Modifier
                                .height(progress.heightDp)
                                .testTag(NOW_PLAYING_PROGRESS_TRACK_TAG),
                            colors = sliderColors,
                            enabled = canSeek,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            ProgressAppearance.HAIRLINE -> {
                val fraction = if (duration > 0L) {
                    (displayMs / duration).coerceIn(0f, 1f)
                } else {
                    0f
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(progress.heightDp)
                        // T8D-03: the compact hairline already publishes this
                        // range info; the expanded one now shares the same
                        // non-interactive progress-semantics contract.
                        .semantics {
                            progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                        }
                        .testTag(NOW_PLAYING_PROGRESS_HAIRLINE_TAG)
                        .background(progress.trackColor),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(progress.activeColor),
                    )
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = formatDuration(displayMs.toLong()),
                style = progress.labelStyle.toTextStyle(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (progress.showRemainingTime) {
                Text(
                    text = formatDuration((duration - displayMs.toLong()).coerceAtLeast(0L)),
                    style = progress.labelStyle.toTextStyle(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * One secondary row for the resolved QUEUE/LYRICS actions (8a §1.3), in
 * document order. A hidden block has no action here, so it has no row entry and
 * no gesture twin.
 */
@Composable
private fun SecondaryRow(
    actions: List<ResolvedSecondaryAction>,
    pane: NowPlayingPane,
    onAction: (PlayerAction) -> Unit,
) {
    val tokens = OmnisonicTheme.tokens
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = tokens.spacing.sm),
    ) {
        actions.forEachIndexed { index, action ->
            if (index > 0) Spacer(Modifier.width(tokens.spacing.lg))
            IconButton(onClick = { onAction(action.action) }) {
                Icon(
                    imageVector = when (action.action) {
                        PlayerAction.OPEN_QUEUE -> Icons.Filled.QueueMusic
                        PlayerAction.OPEN_LYRICS -> Icons.AutoMirrored.Filled.Notes
                        else -> Icons.Filled.MoreVert
                    },
                    contentDescription = secondaryActionLabel(action.action),
                    tint = when {
                        action.action == PlayerAction.OPEN_LYRICS && pane == NowPlayingPane.LYRICS ->
                            MaterialTheme.colorScheme.primary
                        action.action == PlayerAction.OPEN_LYRICS ->
                            MaterialTheme.colorScheme.onSurfaceVariant
                        else -> LocalContentColor.current
                    },
                )
            }
        }
    }
}

@Composable
private fun secondaryActionLabel(action: PlayerAction): String = when (action) {
    PlayerAction.OPEN_QUEUE -> stringResource(R.string.now_playing_queue)
    PlayerAction.OPEN_LYRICS -> stringResource(R.string.now_playing_lyrics)
    else -> ""
}

/**
 * Lyrics half of the art block (D-23). The data layer lands later, so
 * [LyricsUiState] usually has no lines and the pane shows its empty state. The
 * text stays a leaf: a vertical drag the pane cannot scroll falls through to
 * the sheet, while overflowing text consumes its own drags.
 */
@Composable
private fun LyricsPane(lyrics: LyricsUiState) {
    val tokens = OmnisonicTheme.tokens
    Box(
        modifier = Modifier
            .size(tokens.imagery.nowPlayingArtSize)
            .padding(horizontal = tokens.spacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        if (lyrics.isEmpty) {
            Text(
                text = stringResource(R.string.now_playing_no_lyrics),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                lyrics.lines.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun NowPlayingEmpty(
    onOpenLibrary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.md),
            modifier = Modifier.padding(horizontal = tokens.layout.pagePadding),
        ) {
            Text(
                text = stringResource(R.string.now_playing_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.now_playing_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onOpenLibrary) {
                Text(stringResource(R.string.now_playing_open_library))
            }
        }
    }
}

/**
 * Vertical drag plumbing of the player sheet (ui/player-sheet.md §2): claims a
 * drag once it is vertical-dominant and no child consumed it, moves the sheet
 * live, and on release hands the velocity to the host. Without a host the
 * gesture settles by the `SpacingTokens.xxl` threshold, which is the button
 * twin's drag default. [queueSwipeEnabled] is false when the resolved layout has
 * no visible QUEUE action, so the pull-up path disappears with its twin.
 */
@Composable
private fun Modifier.playerSheetDrag(
    thresholdPx: Float,
    sheetDrag: PlayerSheetDrag?,
    queueSwipeEnabled: Boolean,
    onOpenQueue: () -> Unit,
    onCollapse: () -> Unit,
): Modifier {
    // Host lambdas change identity every frame while the sheet moves; reading
    // them through state keeps the pointer handler (and any drag in flight)
    // alive across those recompositions.
    val currentDrag = rememberUpdatedState(sheetDrag)
    val currentQueueSwipe = rememberUpdatedState(queueSwipeEnabled)
    val currentOpenQueue = rememberUpdatedState(onOpenQueue)
    val currentCollapse = rememberUpdatedState(onCollapse)
    return pointerInput(thresholdPx) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val tracker = PlayerSheetVelocity()
            tracker.add(down)
            var dx = 0f
            var dy = 0f
            var claimed = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                val delta = change.positionChange()
                tracker.add(change)
                dx += delta.x
                dy += delta.y
                if (!claimed) {
                    // A child that already started its own drag (art swipe,
                    // slider) owns this gesture; never fight it.
                    if (change.isConsumed) break
                    if (abs(dy) > abs(dx) && abs(dy) >= viewConfiguration.touchSlop) {
                        claimed = true
                    }
                }
                if (claimed) {
                    change.consume()
                    currentDrag.value?.onDrag(delta.y)
                }
                if (!change.pressed) {
                    if (claimed) {
                        val drag = currentDrag.value
                        if (drag != null) {
                            drag.onRelease(tracker.velocityY())
                        } else {
                            when {
                                dy <= -thresholdPx && currentQueueSwipe.value ->
                                    currentOpenQueue.value()
                                dy >= thresholdPx -> currentCollapse.value()
                            }
                        }
                    }
                    break
                }
            }
        }
    }
}

/**
 * Preview/test fallback for a slot dispatch (goldens and previews pass no
 * host). Production supplies [PlayerActionCommands.dispatch] from
 * [NowPlayingRoute], which stays the only production action matrix (TODO 8c).
 */
private fun previewPlayerAction(
    action: PlayerAction,
    state: NowPlayingUiState,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenQueue: () -> Unit,
    onTogglePane: () -> Unit,
    seekBackMs: Long,
    seekForwardMs: Long,
) {
    when (action) {
        PlayerAction.NONE -> Unit
        PlayerAction.PLAY_PAUSE -> onTogglePlayPause()
        PlayerAction.PREVIOUS -> onPrevious()
        PlayerAction.NEXT -> onNext()
        PlayerAction.SHUFFLE -> onToggleShuffle()
        PlayerAction.REPEAT -> onCycleRepeat()
        PlayerAction.SEEK_BACK_10 -> onSeek((state.positionMs - seekBackMs).coerceAtLeast(0L))
        PlayerAction.SEEK_FORWARD_10 -> onSeek(state.positionMs + seekForwardMs)
        PlayerAction.OPEN_QUEUE -> onOpenQueue()
        PlayerAction.OPEN_LYRICS -> onTogglePane()
        PlayerAction.STOP -> error(
            "STOP is confirmed in its slot and dispatched by PlayerActionCommands (D-89)",
        )
        PlayerAction.FAVORITE,
        PlayerAction.SLEEP_TIMER,
        -> throw IllegalArgumentException("action '${action.name}' is not supported (D-89)")
    }
}

/** Test/consumer seam for the rendered slider track geometry (T8D-03). */
internal const val NOW_PLAYING_PROGRESS_TRACK_TAG = "now-playing-progress-track"

/** Test/consumer seam for the rendered expanded hairline geometry (T8D-03). */
internal const val NOW_PLAYING_PROGRESS_HAIRLINE_TAG = "now-playing-progress-hairline"

private const val GESTURE_ART_TAP = "art-tap"
private const val GESTURE_ART_PREVIOUS = "art-previous"
private const val GESTURE_ART_NEXT = "art-next"
private const val GESTURE_ART_QUEUE = "art-queue"
private const val GESTURE_ART_COLLAPSE = "art-collapse"
