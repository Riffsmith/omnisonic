package app.omnisonic.style

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.ControlButtonSize
import app.omnisonic.core.model.style.ControlButtonStyle
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.ProgressAppearance
import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleControlButton
import app.omnisonic.core.model.style.StyleDecodeResult
import app.omnisonic.core.model.style.StyleDecoder
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleExpandedPlayer
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleProgress
import app.omnisonic.core.model.style.StyleTextBlock
import app.omnisonic.core.model.style.StyleTextBlocks
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.jupiter.api.Test

/**
 * TODO 8a: the typed resolved now-playing layout published as
 * [StyleTokens.nowPlaying] (F-21 semantics: fixed top bar outside the block
 * list, QUEUE/LYRICS as one secondary action row, the art/lyrics host matrix,
 * compact bottom-docked progress).
 */
class NowPlayingLayoutTest {

    private fun nowPlaying(
        compactBlocks: List<NowPlayingBlock> = StyleCompactPlayer.DEFAULT_BLOCKS,
        portraitBlocks: List<NowPlayingBlock> = StyleExpandedPlayer.DEFAULT_BLOCKS,
        landscapeBlocks: List<NowPlayingBlock> = portraitBlocks,
    ): StyleNowPlaying = StyleNowPlaying(
        compact = StyleCompactPlayer(blocks = compactBlocks),
        expanded = OrientationPair(
            portrait = StyleExpandedPlayer(blocks = portraitBlocks),
            landscape = StyleExpandedPlayer(blocks = landscapeBlocks),
        ),
    )

    private fun block(kind: NowPlayingBlockKind, visible: Boolean = true) = NowPlayingBlock(kind, visible)

    @Test
    fun `the default composition resolves today's layout`() {
        val layout = resolveNowPlayingLayout(StyleNowPlaying())

        assertThat(layout.compact.blocks).containsExactly(
            NowPlayingBlockKind.ARTWORK,
            NowPlayingBlockKind.TITLE,
            NowPlayingBlockKind.SUBTITLE,
            NowPlayingBlockKind.CONTROLS,
            NowPlayingBlockKind.PROGRESS,
        ).inOrder()
        for (player in listOf(layout.expanded.portrait, layout.expanded.landscape)) {
            assertThat(player.blocks).containsExactly(
                NowPlayingBlockKind.ARTWORK,
                NowPlayingBlockKind.TITLE,
                NowPlayingBlockKind.SUBTITLE,
                NowPlayingBlockKind.PROGRESS,
                NowPlayingBlockKind.CONTROLS,
            ).inOrder()
            assertThat(player.secondaryActions.map { it.block to it.action }).containsExactly(
                NowPlayingBlockKind.QUEUE to PlayerAction.OPEN_QUEUE,
                NowPlayingBlockKind.LYRICS to PlayerAction.OPEN_LYRICS,
            ).inOrder()
            assertThat(player.topBar.text).isEqualTo(StyleTextBlocks())
            assertThat(player.artHost).isEqualTo(ResolvedArtHost(lyricsAvailable = true))
            assertThat(player.buttons.map { it.action }).containsExactly(
                PlayerAction.SHUFFLE,
                PlayerAction.PREVIOUS,
                PlayerAction.PLAY_PAUSE,
                PlayerAction.NEXT,
                PlayerAction.REPEAT,
            ).inOrder()
            assertThat(player.text.title.template).isEqualTo("%title%")
            assertThat(player.progress.appearance).isEqualTo(ProgressAppearance.SLIDER)
            assertThat(player.progress.showRemainingTime).isTrue()
        }
        assertThat(layout.compact.secondaryActions).isEmpty()
        assertThat(layout.compact.topBar.text).isEqualTo(
            StyleTextBlocks(
                title = StyleTextBlock(template = "%title%"),
                subtitle = StyleTextBlock(template = "%artist%"),
            ),
        )
        assertThat(layout.compact.artHost).isEqualTo(ResolvedArtHost(lyricsAvailable = false))
    }

    @Test
    fun `the resolved layout rides on the tokens and matches the default for a default document`() {
        val document = StyleDocument(id = "style-id", name = "Style name")

        assertThat(StyleTokenResolver.resolve(document).nowPlaying)
            .isEqualTo(resolveNowPlayingLayout(StyleNowPlaying()))
        assertThat(StyleTokenResolver.resolve(document)).isEqualTo(DefaultStyleTokens)
        assertThat(DefaultStyleTokens.nowPlaying).isEqualTo(resolveNowPlayingLayout(StyleNowPlaying()))
    }

    @Test
    fun `the default built-in asset resolves the approved default layout`() {
        val text = File("src/main/assets/styles/builtin-default.json").readText()
        val document = (StyleDecoder.decode(text) as StyleDecodeResult.Decoded).document

        val layout = StyleTokenResolver.resolve(document).nowPlaying

        assertThat(layout.compact.blocks).containsExactly(
            NowPlayingBlockKind.ARTWORK,
            NowPlayingBlockKind.TITLE,
            NowPlayingBlockKind.SUBTITLE,
            NowPlayingBlockKind.CONTROLS,
            NowPlayingBlockKind.PROGRESS,
        ).inOrder()
        assertThat(layout.expanded.portrait.blocks).containsExactly(
            NowPlayingBlockKind.ARTWORK,
            NowPlayingBlockKind.TITLE,
            NowPlayingBlockKind.SUBTITLE,
            NowPlayingBlockKind.PROGRESS,
            NowPlayingBlockKind.CONTROLS,
        ).inOrder()
        assertThat(layout.expanded.landscape.blocks).isEqualTo(layout.expanded.portrait.blocks)
        assertThat(layout.expanded.portrait.secondaryActions.map { it.action }).containsExactly(
            PlayerAction.OPEN_QUEUE,
            PlayerAction.OPEN_LYRICS,
        ).inOrder()
        assertThat(layout.expanded.portrait.topBar.text.title.template).isEqualTo("%title%")
        assertThat(layout.expanded.portrait.artHost).isEqualTo(ResolvedArtHost(lyricsAvailable = true))
    }

    @Test
    fun `each orientation resolves independently`() {
        val landscapeBlocks = listOf(
            block(NowPlayingBlockKind.CONTROLS),
            block(NowPlayingBlockKind.ARTWORK),
            block(NowPlayingBlockKind.TITLE),
            block(NowPlayingBlockKind.SUBTITLE),
            block(NowPlayingBlockKind.PROGRESS),
        )
        val layout = resolveNowPlayingLayout(nowPlaying(landscapeBlocks = landscapeBlocks))

        assertThat(layout.expanded.landscape.blocks).containsExactly(
            NowPlayingBlockKind.CONTROLS,
            NowPlayingBlockKind.ARTWORK,
            NowPlayingBlockKind.TITLE,
            NowPlayingBlockKind.SUBTITLE,
            NowPlayingBlockKind.PROGRESS,
        ).inOrder()
        assertThat(layout.expanded.portrait.blocks).containsExactly(
            NowPlayingBlockKind.ARTWORK,
            NowPlayingBlockKind.TITLE,
            NowPlayingBlockKind.SUBTITLE,
            NowPlayingBlockKind.PROGRESS,
            NowPlayingBlockKind.CONTROLS,
        ).inOrder()
        assertThat(layout.compact.blocks.map { it }).isNotEqualTo(layout.expanded.landscape.blocks)
    }

    @Test
    fun `a reordered and partially hidden block list resolves in document order`() {
        val portraitBlocks = listOf(
            block(NowPlayingBlockKind.CONTROLS),
            block(NowPlayingBlockKind.ARTWORK),
            block(NowPlayingBlockKind.TITLE, visible = false),
            block(NowPlayingBlockKind.SUBTITLE),
            block(NowPlayingBlockKind.PROGRESS),
            block(NowPlayingBlockKind.QUEUE),
            block(NowPlayingBlockKind.LYRICS, visible = false),
        )
        val layout = resolveNowPlayingLayout(nowPlaying(portraitBlocks = portraitBlocks))
        val portrait = layout.expanded.portrait

        assertThat(portrait.blocks).containsExactly(
            NowPlayingBlockKind.CONTROLS,
            NowPlayingBlockKind.ARTWORK,
            NowPlayingBlockKind.SUBTITLE,
            NowPlayingBlockKind.PROGRESS,
        ).inOrder()
        assertThat(portrait.secondaryActions.map { it.block to it.action }).containsExactly(
            NowPlayingBlockKind.QUEUE to PlayerAction.OPEN_QUEUE,
        )
        // The fixed top bar keeps its own text even when TITLE/SUBTITLE are hidden.
        assertThat(portrait.topBar.text).isEqualTo(StyleTextBlocks())
    }

    @Test
    fun `hidden QUEUE and LYRICS blocks drop their secondary-row actions`() {
        val portraitBlocks = StyleExpandedPlayer.DEFAULT_BLOCKS.map { block ->
            when (block.kind) {
                NowPlayingBlockKind.QUEUE -> block.copy(visible = false)
                NowPlayingBlockKind.LYRICS -> block.copy(visible = false)
                else -> block
            }
        }
        val layout = resolveNowPlayingLayout(
            nowPlaying(
                portraitBlocks = portraitBlocks,
                landscapeBlocks = StyleExpandedPlayer.DEFAULT_BLOCKS,
            ),
        )

        assertThat(layout.expanded.portrait.secondaryActions).isEmpty()
        assertThat(layout.expanded.landscape.secondaryActions).hasSize(2)
    }

    @Test
    fun `ARTWORK hidden omits the whole art and lyrics host region`() {
        val portraitBlocks = StyleExpandedPlayer.DEFAULT_BLOCKS.map { block ->
            if (block.kind == NowPlayingBlockKind.ARTWORK) block.copy(visible = false) else block
        }
        val layout = resolveNowPlayingLayout(
            nowPlaying(
                portraitBlocks = portraitBlocks,
                landscapeBlocks = StyleExpandedPlayer.DEFAULT_BLOCKS,
            ),
        )

        assertThat(layout.expanded.portrait.artHost).isNull()
        assertThat(layout.expanded.portrait.blocks).doesNotContain(NowPlayingBlockKind.ARTWORK)
        assertThat(layout.expanded.landscape.artHost).isNotNull()
    }

    @Test
    fun `both ARTWORK and LYRICS hidden omit the region`() {
        val portraitBlocks = StyleExpandedPlayer.DEFAULT_BLOCKS.map { block ->
            when (block.kind) {
                NowPlayingBlockKind.ARTWORK, NowPlayingBlockKind.LYRICS -> block.copy(visible = false)
                else -> block
            }
        }
        val layout = resolveNowPlayingLayout(
            nowPlaying(
                portraitBlocks = portraitBlocks,
                landscapeBlocks = StyleExpandedPlayer.DEFAULT_BLOCKS,
            ),
        )

        assertThat(layout.expanded.portrait.artHost).isNull()
        assertThat(layout.expanded.portrait.secondaryActions.map { it.block })
            .containsExactly(NowPlayingBlockKind.QUEUE)
    }

    @Test
    fun `LYRICS hidden forces effective COVER without destroying the saved pane state`() {
        val portraitBlocks = StyleExpandedPlayer.DEFAULT_BLOCKS.map { block ->
            if (block.kind == NowPlayingBlockKind.LYRICS) block.copy(visible = false) else block
        }
        val nowPlaying = nowPlaying(
            portraitBlocks = portraitBlocks,
            landscapeBlocks = StyleExpandedPlayer.DEFAULT_BLOCKS,
        )
        val layout = resolveNowPlayingLayout(nowPlaying)

        assertThat(layout.expanded.portrait.artHost).isEqualTo(ResolvedArtHost(lyricsAvailable = false))
        // The saved pane state is untouched: the document still carries the
        // LYRICS block entry, only its effective availability is forced off.
        assertThat(nowPlaying.expanded.portrait.blocks.single { it.kind == NowPlayingBlockKind.LYRICS }.visible)
            .isFalse()
        assertThat(layout.expanded.portrait.secondaryActions.map { it.block to it.action })
            .containsExactly(NowPlayingBlockKind.QUEUE to PlayerAction.OPEN_QUEUE)
        assertThat(layout.expanded.landscape.artHost).isEqualTo(ResolvedArtHost(lyricsAvailable = true))
    }

    @Test
    fun `compact progress is bottom-docked and expanded progress is not`() {
        val layout = resolveNowPlayingLayout(StyleNowPlaying())

        assertThat(layout.compact.progress.bottomDocked).isTrue()
        assertThat(layout.compact.progress.appearance).isEqualTo(ProgressAppearance.HAIRLINE)
        assertThat(layout.compact.progress.heightDp).isEqualTo(2.dp)
        assertThat(layout.compact.progress.showRemainingTime).isFalse()
        for (player in listOf(layout.expanded.portrait, layout.expanded.landscape)) {
            assertThat(player.progress.bottomDocked).isFalse()
            assertThat(player.progress.appearance).isEqualTo(ProgressAppearance.SLIDER)
            assertThat(player.progress.heightDp).isEqualTo(4.dp)
            assertThat(player.progress.showRemainingTime).isTrue()
        }
    }

    @Test
    fun `NONE slots render no button and keep the remaining slot order`() {
        val nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(
                buttons = listOf(
                    StyleControlButton(PlayerAction.NONE),
                    StyleControlButton(PlayerAction.NEXT),
                    StyleControlButton(PlayerAction.NONE),
                    StyleControlButton(PlayerAction.PLAY_PAUSE),
                ),
            ),
        )

        val buttons = resolveNowPlayingLayout(nowPlaying).compact.buttons

        assertThat(buttons.map { it.action }).containsExactly(
            PlayerAction.NEXT,
            PlayerAction.PLAY_PAUSE,
        ).inOrder()
    }

    @Test
    fun `an empty button list resolves no slots`() {
        val nowPlaying = StyleNowPlaying(compact = StyleCompactPlayer(buttons = emptyList()))

        assertThat(resolveNowPlayingLayout(nowPlaying).compact.buttons).isEmpty()
    }

    @Test
    fun `every slot style and size maps to its resolved tokens`() {
        val tokens = ControlButtonTokens()
        for (style in ControlButtonStyle.entries) {
            for (size in ControlButtonSize.entries) {
                val nowPlaying = StyleNowPlaying(
                    compact = StyleCompactPlayer(
                        buttons = listOf(
                            StyleControlButton(
                                action = PlayerAction.PLAY_PAUSE,
                                style = style,
                                size = size,
                            ),
                        ),
                    ),
                )

                val button = resolveNowPlayingLayout(nowPlaying, tokens).compact.buttons.single()

                assertThat(button.style).isEqualTo(style)
                assertThat(button.size).isEqualTo(
                    when (size) {
                        ControlButtonSize.SMALL -> tokens.small
                        ControlButtonSize.MEDIUM -> tokens.medium
                        ControlButtonSize.LARGE -> tokens.large
                    },
                )
            }
        }
    }

    @Test
    fun `default slots keep their shipped medium and large token sizes`() {
        val tokens = ControlButtonTokens()
        val layout = resolveNowPlayingLayout(StyleNowPlaying(), tokens)

        assertThat(layout.compact.buttons.single { it.action == PlayerAction.PLAY_PAUSE }.size)
            .isEqualTo(tokens.medium)
        assertThat(layout.expanded.portrait.buttons.single { it.action == PlayerAction.PLAY_PAUSE }.size)
            .isEqualTo(tokens.large)
    }

    private fun progressPlayer(
        compact: StyleProgress = StyleProgress(),
        portrait: StyleProgress = StyleProgress(),
        landscape: StyleProgress = StyleProgress(),
    ): StyleNowPlaying = StyleNowPlaying(
        compact = StyleCompactPlayer(progress = compact),
        expanded = OrientationPair(
            portrait = StyleExpandedPlayer(progress = portrait),
            landscape = StyleExpandedPlayer(progress = landscape),
        ),
    )

    @Test
    fun `default progress is token-backed in both variants`() {
        val tokens = DefaultStyleTokens
        val layout = tokens.nowPlaying

        assertThat(layout.compact.progress.appearance).isEqualTo(ProgressAppearance.HAIRLINE)
        assertThat(layout.compact.progress.heightDp).isEqualTo(2.dp)
        assertThat(layout.compact.progress.showRemainingTime).isFalse()
        assertThat(layout.compact.progress.bottomDocked).isTrue()
        for (player in listOf(layout.expanded.portrait, layout.expanded.landscape)) {
            assertThat(player.progress.appearance).isEqualTo(ProgressAppearance.SLIDER)
            assertThat(player.progress.heightDp).isEqualTo(4.dp)
            assertThat(player.progress.showRemainingTime).isTrue()
            assertThat(player.progress.bottomDocked).isFalse()
        }
        for (progress in listOf(
            layout.compact.progress,
            layout.expanded.portrait.progress,
            layout.expanded.landscape.progress,
        )) {
            assertThat(progress.trackColor).isEqualTo(tokens.colors.progressTrack)
            assertThat(progress.activeColor).isEqualTo(tokens.colors.progressActive)
            assertThat(progress.labelStyle).isEqualTo(tokens.typography.caption)
        }
    }

    @Test
    fun `each progress value maps to the expected composition`() {
        for (appearance in ProgressAppearance.entries) {
            for (showRemaining in listOf(true, false)) {
                val style = StyleProgress(
                    appearance = appearance,
                    heightDp = 4f,
                    showRemainingTime = showRemaining,
                )
                val layout = resolveNowPlayingLayout(
                    progressPlayer(compact = style, portrait = style, landscape = style),
                )

                for (player in listOf(layout.compact, layout.expanded.portrait, layout.expanded.landscape)) {
                    assertThat(player.progress.appearance).isEqualTo(appearance)
                    assertThat(player.progress.heightDp).isEqualTo(4.dp)
                    assertThat(player.progress.showRemainingTime).isEqualTo(showRemaining)
                }
                assertThat(layout.compact.progress.bottomDocked).isTrue()
                assertThat(layout.expanded.portrait.progress.bottomDocked).isFalse()
                assertThat(layout.expanded.landscape.progress.bottomDocked).isFalse()
            }
        }
    }

    @Test
    fun `both expansions resolve progress independently and keep the remaining-time default`() {
        val layout = resolveNowPlayingLayout(
            StyleNowPlaying(
                expanded = OrientationPair(
                    portrait = StyleExpandedPlayer(
                        progress = StyleProgress(
                            appearance = ProgressAppearance.HAIRLINE,
                            heightDp = 6f,
                            showRemainingTime = false,
                        ),
                    ),
                    landscape = StyleExpandedPlayer(),
                ),
            ),
        )

        assertThat(layout.expanded.portrait.progress.appearance).isEqualTo(ProgressAppearance.HAIRLINE)
        assertThat(layout.expanded.portrait.progress.heightDp).isEqualTo(6.dp)
        assertThat(layout.expanded.portrait.progress.showRemainingTime).isFalse()
        assertThat(layout.expanded.landscape.progress.appearance).isEqualTo(ProgressAppearance.SLIDER)
        assertThat(layout.expanded.landscape.progress.heightDp).isEqualTo(4.dp)
        assertThat(layout.expanded.landscape.progress.showRemainingTime).isTrue()
        assertThat(layout.compact.progress.appearance).isEqualTo(ProgressAppearance.HAIRLINE)
    }

    @Test
    fun `progress heights clamp into their appearance range`() {
        val tokens = ProgressTokens(
            trackColor = Color.Red,
            activeColor = Color.Green,
            labelStyle = DefaultStyleTokens.typography.caption,
        )
        val hairlineCases = mapOf(0f to 1.dp, 2f to 2.dp, 40f to 8.dp, 64f to 8.dp)
        for ((input, expected) in hairlineCases) {
            val layout = resolveNowPlayingLayout(
                progressPlayer(compact = StyleProgress(ProgressAppearance.HAIRLINE, input)),
                progressTokens = tokens,
            )
            assertThat(layout.compact.progress.heightDp).isEqualTo(expected)
        }
        val sliderCases = mapOf(0f to 1.dp, 4f to 4.dp, 64f to 64.dp)
        for ((input, expected) in sliderCases) {
            val layout = resolveNowPlayingLayout(
                progressPlayer(portrait = StyleProgress(ProgressAppearance.SLIDER, input)),
                progressTokens = tokens,
            )
            assertThat(layout.expanded.portrait.progress.heightDp).isEqualTo(expected)
        }
    }

    @Test
    fun `progress size clamps apply in both variants and honour custom ranges`() {
        val tokens = ProgressTokens(
            trackColor = Color.Red,
            activeColor = Color.Green,
            labelStyle = DefaultStyleTokens.typography.caption,
            hairlineHeight = 3.dp..5.dp,
            sliderHeight = 6.dp..8.dp,
        )
        val layout = resolveNowPlayingLayout(
            progressPlayer(
                compact = StyleProgress(ProgressAppearance.HAIRLINE, 0f),
                portrait = StyleProgress(ProgressAppearance.SLIDER, 64f),
                landscape = StyleProgress(ProgressAppearance.SLIDER, 7f),
            ),
            progressTokens = tokens,
        )

        assertThat(layout.compact.progress.heightDp).isEqualTo(3.dp)
        assertThat(layout.expanded.portrait.progress.heightDp).isEqualTo(8.dp)
        assertThat(layout.expanded.landscape.progress.heightDp).isEqualTo(7.dp)
        for (player in listOf(layout.compact, layout.expanded.portrait, layout.expanded.landscape)) {
            assertThat(player.progress.trackColor).isEqualTo(Color.Red)
            assertThat(player.progress.activeColor).isEqualTo(Color.Green)
        }
    }

    @Test
    fun `progress colours and labels come from the token input only`() {
        val tokens = ProgressTokens(
            trackColor = Color(0xFF112233),
            activeColor = Color(0xFF445566),
            labelStyle = DefaultStyleTokens.typography.labelSmall,
        )
        val layout = resolveNowPlayingLayout(StyleNowPlaying(), progressTokens = tokens)

        for (player in listOf(layout.compact, layout.expanded.portrait, layout.expanded.landscape)) {
            assertThat(player.progress.trackColor).isEqualTo(Color(0xFF112233))
            assertThat(player.progress.activeColor).isEqualTo(Color(0xFF445566))
            assertThat(player.progress.labelStyle).isEqualTo(DefaultStyleTokens.typography.labelSmall)
        }
        assertThat(layout.compact.progress.activeColor).isNotEqualTo(DefaultStyleTokens.colors.progressActive)
    }

    @Test
    fun `a style edit changes the size but never the colour roles`() {
        val base = StyleDocument(id = "style-id", name = "Style name")
        val compact = base.nowPlaying.compact.copy(
            progress = StyleProgress(appearance = ProgressAppearance.HAIRLINE, heightDp = 42f),
        )
        val tokens = StyleTokenResolver.resolve(
            base.copy(nowPlaying = base.nowPlaying.copy(compact = compact)),
        )
        val progress = tokens.nowPlaying.compact.progress

        assertThat(progress.heightDp).isEqualTo(8.dp)
        assertThat(progress.trackColor).isEqualTo(tokens.colors.progressTrack)
        assertThat(progress.activeColor).isEqualTo(tokens.colors.progressActive)
        assertThat(tokens.nowPlaying.expanded.portrait.progress.trackColor)
            .isEqualTo(tokens.colors.progressTrack)
        assertThat(tokens.nowPlaying.expanded.portrait.progress.activeColor)
            .isEqualTo(tokens.colors.progressActive)
    }

    @Test
    fun `the compact hairline keeps the D-19 two dp token`() {
        val tokens = StyleTokenResolver.resolve(StyleDocument(id = "style-id", name = "Style name"))

        assertThat(tokens.layout.miniPlayerProgressHeight).isEqualTo(2.dp)
        assertThat(tokens.nowPlaying.compact.progress.appearance).isEqualTo(ProgressAppearance.HAIRLINE)
        assertThat(tokens.nowPlaying.compact.progress.heightDp)
            .isEqualTo(tokens.layout.miniPlayerProgressHeight)
        assertThat(tokens.nowPlaying.compact.progress.bottomDocked).isTrue()
    }
}
