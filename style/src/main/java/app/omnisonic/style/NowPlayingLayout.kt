package app.omnisonic.style

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.CompactPlayerSize
import app.omnisonic.core.model.style.ControlButtonSize
import app.omnisonic.core.model.style.ControlButtonStyle
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.ProgressAppearance
import app.omnisonic.core.model.style.StyleColorChoice
import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleControlButton
import app.omnisonic.core.model.style.StyleExpandedPlayer
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleProgress
import app.omnisonic.core.model.style.StyleTextBlocks
import app.omnisonic.core.model.style.StyleTopBar
import app.omnisonic.core.model.style.ThumbnailRotation
import app.omnisonic.core.model.style.ThumbnailShape

/**
 * The typed resolved now-playing layout (TODO 8a, F-21), published as
 * [StyleTokens.nowPlaying]: the only data a renderer needs. The input is a
 * decoded — hence duplicate-free and D-90-valid — `StyleNowPlaying`, so this
 * resolution is total and has no fallback path.
 *
 * Semantics (`docs/omnisonic/style/style-nowplaying.md` §Blocks):
 * - [ResolvedNowPlayingPlayer.blocks] holds the visible content blocks in
 *   document order with their stable kind keys; QUEUE/LYRICS never appear here,
 *   they resolve into [ResolvedNowPlayingPlayer.secondaryActions].
 * - The fixed top bar sits outside the block list with its own text, independent
 *   of the TITLE/SUBTITLE blocks.
 * - [ResolvedNowPlayingPlayer.artHost] is `null` when the ARTWORK block is
 *   hidden (the whole art/lyrics region is omitted, including the both-hidden
 *   case); a hidden LYRICS block forces the effective pane to COVER through
 *   [ResolvedArtHost.lyricsAvailable] without touching the saved pane state.
 * - Compact progress is structurally bottom-docked
 *   ([ResolvedProgress.bottomDocked]).
 * - [ResolvedNowPlayingPlayer.buttons] keeps the document's slot order, drops
 *   NONE slots (they render nothing) and resolves each slot's size through
 *   [ControlButtonTokens] (TODO 8c).
 */
@Immutable
data class ResolvedNowPlayingLayout(
    val compact: ResolvedNowPlayingPlayer,
    val expanded: OrientationPair<ResolvedNowPlayingPlayer>,
)

@Immutable
data class ResolvedNowPlayingPlayer(
    val blocks: List<NowPlayingBlockKind>,
    val topBar: StyleTopBar,
    val secondaryActions: List<ResolvedSecondaryAction>,
    val buttons: List<ResolvedControlButton>,
    val text: StyleTextBlocks,
    val progress: ResolvedProgress,
    val artHost: ResolvedArtHost?,
    val compactChrome: ResolvedCompactChrome? = null,
)

@Immutable
data class ResolvedInsets(val top: Dp, val start: Dp, val end: Dp, val bottom: Dp)

@Immutable
data class ResolvedCompactGeometry(
    val size: CompactPlayerSize,
    val barHeight: Dp,
    val margins: ResolvedInsets,
    val cornerRadius: Dp,
    val leftHanded: Boolean,
)

@Immutable
data class ResolvedThumbnail(
    val shape: ThumbnailShape,
    /** `null` keeps the cover corner token; 0 dp for SQUARE, size * percent / 100 otherwise. */
    val cornerRadius: Dp?,
    val clickTogglesPlayPause: Boolean,
    val showPauseButton: Boolean,
    val degreesPerSecond: Float,
)

@Immutable
data class ResolvedSeek(val backMs: Long, val forwardMs: Long)

@Immutable
data class ResolvedCompactChrome(
    val geometry: ResolvedCompactGeometry,
    val thumbnail: ResolvedThumbnail,
    val seek: ResolvedSeek,
    val buttonColor: Color?,
    val capabilities: CompactPlayerCapabilities = CompactPlayerCapabilities(),
)

/**
 * Renderer capability result for the compact player chrome (UI spec 06).
 * Defaults describe this Android build honestly:
 * - no floating mini-player surface exists;
 * - thumbnail rotation is painted by the Compose renderer;
 * - animated artwork decoding, artwork colour extraction, swipe-to-skip and
 *   buffered-progress painting are not available.
 *
 * The editor shows unsupported controls disabled with an explanation and the
 * schema keeps the unsupported fields out, so a capability can never persist
 * configuration this renderer cannot paint.
 */
@Immutable
data class CompactPlayerCapabilities(
    val floatingSurface: Boolean = false,
    val floatingProtection: Boolean = false,
    val floatingShadow: Boolean = false,
    val thumbnailRotation: Boolean = true,
    val animatedArtwork: Boolean = false,
    val adaptivePrimaryColor: Boolean = false,
    val swipeToSkip: Boolean = false,
    val progressBuffer: Boolean = false,
)

/** A visible QUEUE or LYRICS block resolved to its action on the shared secondary row. */
@Immutable
data class ResolvedSecondaryAction(
    val block: NowPlayingBlockKind,
    val action: PlayerAction,
)

@Immutable
data class ControlButtonTokens(
    val small: Dp = 40.dp,
    val medium: Dp = 48.dp,
    val large: Dp = 64.dp,
)

/** One ordered, ready-to-render control slot: action plus its resolved style and size. */
@Immutable
data class ResolvedControlButton(
    val action: PlayerAction,
    val style: ControlButtonStyle,
    val size: Dp,
)

/**
 * Presentation inputs for the progress/slider (TODO 8d), derived from the
 * existing colour, typography and spacing roles — no new colour key and no new
 * appearance vocabulary (`docs/omnisonic/style/style-nowplaying.md` §4).
 *
 * [hairlineHeight] and [sliderHeight] are the render clamps over the decoder's
 * `progress.heightDp` range (0..64): a zero height would render nothing and a
 * hairline stops being a hairline past its cap. The clamps are presentation
 * policy, not a schema field.
 */
@Immutable
data class ProgressTokens(
    val trackColor: Color,
    val activeColor: Color,
    val labelStyle: TypeToken,
    val hairlineHeight: ClosedRange<Dp> = 1.dp..8.dp,
    val sliderHeight: ClosedRange<Dp> = 1.dp..64.dp,
) {
    fun clampHeight(appearance: ProgressAppearance, heightDp: Dp): Dp {
        val range = when (appearance) {
            ProgressAppearance.HAIRLINE -> hairlineHeight
            ProgressAppearance.SLIDER -> sliderHeight
        }
        return heightDp.coerceIn(range.start, range.endInclusive)
    }
}

@Immutable
data class ResolvedProgress(
    val appearance: ProgressAppearance,
    val heightDp: Dp,
    val showRemainingTime: Boolean,
    val bottomDocked: Boolean,
    val trackColor: Color,
    val activeColor: Color,
    val labelStyle: TypeToken,
)

@Immutable
data class ResolvedArtHost(
    val lyricsAvailable: Boolean,
)

const val SLOW_THUMBNAIL_ROTATION_DEGREES_PER_SECOND: Float = 12f
const val FAST_THUMBNAIL_ROTATION_DEGREES_PER_SECOND: Float = 36f

fun compactBarHeightFor(size: CompactPlayerSize): Dp = when (size) {
    CompactPlayerSize.SMALL -> 56.dp
    CompactPlayerSize.DEFAULT -> LayoutTokens().nowPlayingBarHeight
    CompactPlayerSize.LARGE -> 76.dp
}

fun resolveNowPlayingLayout(
    nowPlaying: StyleNowPlaying,
    buttonTokens: ControlButtonTokens = ControlButtonTokens(),
    progressTokens: ProgressTokens = DefaultProgressTokens,
    colorResolver: (StyleColorChoice) -> Color = { choice ->
        resolveStyleColorChoice(choice, DefaultStyleTokens.colors)
    },
    thumbnailSize: Dp = ImageryTokens().listThumbSize,
    capabilities: CompactPlayerCapabilities = CompactPlayerCapabilities(),
): ResolvedNowPlayingLayout = ResolvedNowPlayingLayout(
    compact = nowPlaying.compact.resolvePlayer(
        bottomDocked = true,
        buttonTokens = buttonTokens,
        progressTokens = progressTokens,
        colorResolver = colorResolver,
        thumbnailSize = thumbnailSize,
        capabilities = capabilities,
    ),
    expanded = OrientationPair(
        portrait = nowPlaying.expanded.portrait.resolvePlayer(
            bottomDocked = false,
            buttonTokens = buttonTokens,
            progressTokens = progressTokens,
            colorResolver = colorResolver,
        ),
        landscape = nowPlaying.expanded.landscape.resolvePlayer(
            bottomDocked = false,
            buttonTokens = buttonTokens,
            progressTokens = progressTokens,
            colorResolver = colorResolver,
        ),
    ),
)

private fun StyleCompactPlayer.resolvePlayer(
    bottomDocked: Boolean,
    buttonTokens: ControlButtonTokens,
    progressTokens: ProgressTokens,
    colorResolver: (StyleColorChoice) -> Color,
    thumbnailSize: Dp,
    capabilities: CompactPlayerCapabilities,
): ResolvedNowPlayingPlayer {
    val margins = ResolvedInsets(
        top = geometry.margins.top.dp,
        start = geometry.margins.start.dp,
        end = geometry.margins.end.dp,
        bottom = geometry.margins.bottom.dp,
    )
    val thumbnailCorner: Dp? = when (thumbnail.shape) {
        ThumbnailShape.SQUARE -> 0.dp
        ThumbnailShape.CIRCLE -> thumbnailSize * 0.5f
        ThumbnailShape.ROUNDED -> thumbnail.cornerPercent?.let { percent -> thumbnailSize * (percent / 100f) }
    }
    val chrome = ResolvedCompactChrome(
        geometry = ResolvedCompactGeometry(
            size = geometry.size,
            barHeight = compactBarHeightFor(geometry.size),
            margins = margins,
            cornerRadius = geometry.cornerRadiusDp.dp,
            leftHanded = geometry.leftHanded,
        ),
        thumbnail = ResolvedThumbnail(
            shape = thumbnail.shape,
            cornerRadius = thumbnailCorner,
            clickTogglesPlayPause = thumbnail.clickTogglesPlayPause,
            showPauseButton = thumbnail.showPauseButton,
            degreesPerSecond = when (thumbnail.rotation) {
                ThumbnailRotation.NONE -> 0f
                ThumbnailRotation.SLOW -> SLOW_THUMBNAIL_ROTATION_DEGREES_PER_SECOND
                ThumbnailRotation.FAST -> FAST_THUMBNAIL_ROTATION_DEGREES_PER_SECOND
            },
        ),
        seek = ResolvedSeek(
            backMs = seek.backSeconds * 1000L,
            forwardMs = seek.forwardSeconds * 1000L,
        ),
        buttonColor = buttonColor?.let(colorResolver),
        capabilities = capabilities,
    )
    return resolvePlayer(
        blocks = blocks,
        buttons = buttons,
        text = text,
        progress = progress,
        topBar = topBar,
        bottomDocked = bottomDocked,
        buttonTokens = buttonTokens,
        progressTokens = progressTokens,
        colorResolver = colorResolver,
    ).copy(compactChrome = chrome)
}

private fun StyleExpandedPlayer.resolvePlayer(
    bottomDocked: Boolean,
    buttonTokens: ControlButtonTokens,
    progressTokens: ProgressTokens,
    colorResolver: (StyleColorChoice) -> Color,
): ResolvedNowPlayingPlayer =
    resolvePlayer(
        blocks = blocks,
        buttons = buttons,
        text = text,
        progress = progress,
        topBar = topBar,
        bottomDocked = bottomDocked,
        buttonTokens = buttonTokens,
        progressTokens = progressTokens,
        colorResolver = colorResolver,
    )

private fun resolvePlayer(
    blocks: List<NowPlayingBlock>,
    buttons: List<StyleControlButton>,
    text: StyleTextBlocks,
    progress: StyleProgress,
    topBar: StyleTopBar,
    bottomDocked: Boolean,
    buttonTokens: ControlButtonTokens,
    progressTokens: ProgressTokens,
    colorResolver: (StyleColorChoice) -> Color,
): ResolvedNowPlayingPlayer {
    val secondaryActions = blocks
        .filter { it.visible && (it.kind == NowPlayingBlockKind.QUEUE || it.kind == NowPlayingBlockKind.LYRICS) }
        .map { block ->
            ResolvedSecondaryAction(
                block = block.kind,
                action = when (block.kind) {
                    NowPlayingBlockKind.QUEUE -> PlayerAction.OPEN_QUEUE
                    NowPlayingBlockKind.LYRICS -> PlayerAction.OPEN_LYRICS
                    else -> PlayerAction.NONE
                },
            )
        }
    val artworkVisible = blocks.any { it.kind == NowPlayingBlockKind.ARTWORK && it.visible }
    val lyricsVisible = blocks.any { it.kind == NowPlayingBlockKind.LYRICS && it.visible }
    return ResolvedNowPlayingPlayer(
        blocks = blocks
            .filter { it.visible && it.kind != NowPlayingBlockKind.QUEUE && it.kind != NowPlayingBlockKind.LYRICS }
            .map { it.kind },
        topBar = topBar,
        // TODO 8a T8A-04: OPEN_LYRICS only exists while its host does. Hiding
        // ARTWORK omits the art/lyrics region, so the action is suppressed here
        // for every consumer; the stored LYRICS block and the saved pane stay
        // untouched and come back when ARTWORK is visible again.
        secondaryActions = secondaryActions.filter {
            it.action != PlayerAction.OPEN_LYRICS || artworkVisible
        },
        buttons = buttons
            .filter { it.action != PlayerAction.NONE }
            .map { button ->
                ResolvedControlButton(
                    action = button.action,
                    style = button.style,
                    size = when (button.size) {
                        ControlButtonSize.SMALL -> buttonTokens.small
                        ControlButtonSize.MEDIUM -> buttonTokens.medium
                        ControlButtonSize.LARGE -> buttonTokens.large
                    },
                )
            },
        text = text,
        progress = resolveProgress(progress, bottomDocked, progressTokens, colorResolver),
        artHost = if (artworkVisible) ResolvedArtHost(lyricsAvailable = lyricsVisible) else null,
    )
}

private fun resolveProgress(
    progress: StyleProgress,
    bottomDocked: Boolean,
    progressTokens: ProgressTokens,
    colorResolver: (StyleColorChoice) -> Color,
): ResolvedProgress {
    val chosenActive = progress.color?.let(colorResolver) ?: progressTokens.activeColor
    val track = if (progress.invertColors) chosenActive else progressTokens.trackColor
    val active = if (progress.invertColors) progressTokens.trackColor else chosenActive
    return ResolvedProgress(
        appearance = progress.appearance,
        heightDp = progressTokens.clampHeight(progress.appearance, progress.heightDp.dp),
        showRemainingTime = progress.showRemainingTime,
        bottomDocked = bottomDocked,
        trackColor = track,
        activeColor = active,
        labelStyle = progressTokens.labelStyle,
    )
}
