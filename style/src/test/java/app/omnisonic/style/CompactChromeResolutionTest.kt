package app.omnisonic.style

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.CompactPlayerSize
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.ProgressAppearance
import app.omnisonic.core.model.style.StyleColorChoice
import app.omnisonic.core.model.style.StyleColorRole
import app.omnisonic.core.model.style.StyleCompactGeometry
import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleControlButton
import app.omnisonic.core.model.style.StyleDecodeResult
import app.omnisonic.core.model.style.StyleDecoder
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleInsets
import app.omnisonic.core.model.style.StyleMigrationResult
import app.omnisonic.core.model.style.StyleMigrator
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleProgress
import app.omnisonic.core.model.style.StyleSeek
import app.omnisonic.core.model.style.StyleThumbnail
import app.omnisonic.core.model.style.ThumbnailRotation
import app.omnisonic.core.model.style.ThumbnailShape
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class CompactChromeResolutionTest {

    private fun tokens(compact: StyleCompactPlayer): StyleTokens =
        StyleTokenResolver.resolve(
            StyleDocument(
                id = "style-id",
                name = "Style name",
                nowPlaying = StyleNowPlaying(compact = compact),
            ),
        )

    @Test
    fun `defaults resolve to today's compact chrome and leave expanded players untouched`() {
        val layout = resolveNowPlayingLayout(StyleNowPlaying())

        val chrome = checkNotNull(layout.compact.compactChrome)
        assertThat(chrome.geometry.size).isEqualTo(CompactPlayerSize.DEFAULT)
        assertThat(chrome.geometry.barHeight).isEqualTo(64.dp)
        assertThat(chrome.geometry.margins).isEqualTo(
            ResolvedInsets(top = 0.dp, start = 0.dp, end = 0.dp, bottom = 0.dp),
        )
        assertThat(chrome.geometry.cornerRadius).isEqualTo(0.dp)
        assertThat(chrome.geometry.leftHanded).isFalse()
        assertThat(chrome.thumbnail).isEqualTo(
            ResolvedThumbnail(
                shape = ThumbnailShape.ROUNDED,
                cornerRadius = null,
                clickTogglesPlayPause = false,
                showPauseButton = false,
                degreesPerSecond = 0f,
            ),
        )
        assertThat(chrome.seek).isEqualTo(ResolvedSeek(backMs = 10_000L, forwardMs = 10_000L))
        assertThat(chrome.buttonColor).isNull()
        assertThat(layout.expanded.portrait.compactChrome).isNull()
        assertThat(layout.expanded.landscape.compactChrome).isNull()
        assertThat(layout.compact.progress.trackColor).isEqualTo(DefaultStyleTokens.colors.progressTrack)
        assertThat(layout.compact.progress.activeColor).isEqualTo(DefaultStyleTokens.colors.progressActive)
    }

    @Test
    fun `size presets set the bar height and publish it through the layout token`() {
        val expected = mapOf(
            CompactPlayerSize.SMALL to 56.dp,
            CompactPlayerSize.DEFAULT to 64.dp,
            CompactPlayerSize.LARGE to 76.dp,
        )
        for ((size, height) in expected) {
            val resolved = tokens(
                StyleCompactPlayer(geometry = StyleCompactGeometry(size = size)),
            )

            assertThat(compactBarHeightFor(size)).isEqualTo(height)
            assertThat(resolved.layout.nowPlayingBarHeight).isEqualTo(height)
            assertThat(resolved.nowPlaying.compact.compactChrome?.geometry?.barHeight)
                .isEqualTo(height)
        }
    }

    @Test
    fun `margins corner radius and handedness resolve without reordering stored entries`() {
        val compact = StyleCompactPlayer(
            blocks = listOf(
                NowPlayingBlock(NowPlayingBlockKind.TITLE),
                NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
            ),
            buttons = listOf(
                StyleControlButton(PlayerAction.PLAY_PAUSE),
                StyleControlButton(PlayerAction.NEXT),
            ),
            geometry = StyleCompactGeometry(
                margins = StyleInsets(top = 4f, start = 8f, end = 12f, bottom = 16f),
                cornerRadiusDp = 20f,
                leftHanded = true,
            ),
        )

        val layout = StyleTokenResolver.resolve(
            StyleDocument(id = "style-id", name = "Style name", nowPlaying = StyleNowPlaying(compact = compact)),
        ).nowPlaying

        val chrome = checkNotNull(layout.compact.compactChrome)
        assertThat(chrome.geometry.margins).isEqualTo(
            ResolvedInsets(top = 4.dp, start = 8.dp, end = 12.dp, bottom = 16.dp),
        )
        assertThat(chrome.geometry.cornerRadius).isEqualTo(20.dp)
        assertThat(chrome.geometry.leftHanded).isTrue()
        assertThat(layout.compact.blocks).containsExactly(
            NowPlayingBlockKind.TITLE,
            NowPlayingBlockKind.ARTWORK,
            NowPlayingBlockKind.CONTROLS,
            NowPlayingBlockKind.PROGRESS,
        ).inOrder()
        assertThat(layout.compact.buttons.map { it.action }).containsExactly(
            PlayerAction.PLAY_PAUSE,
            PlayerAction.NEXT,
        ).inOrder()
    }

    @Test
    fun `thumbnail shape and corner percent resolve against the thumbnail size`() {
        val roundedDefault = checkNotNull(tokens(StyleCompactPlayer())
            .nowPlaying.compact.compactChrome).thumbnail
        assertThat(roundedDefault.cornerRadius).isNull()

        val square = checkNotNull(tokens(
            StyleCompactPlayer(thumbnail = StyleThumbnail(shape = ThumbnailShape.SQUARE)),
        ).nowPlaying.compact.compactChrome).thumbnail
        assertThat(square.shape).isEqualTo(ThumbnailShape.SQUARE)
        assertThat(square.cornerRadius).isEqualTo(0.dp)

        val circle = checkNotNull(tokens(
            StyleCompactPlayer(thumbnail = StyleThumbnail(shape = ThumbnailShape.CIRCLE)),
        ).nowPlaying.compact.compactChrome).thumbnail
        assertThat(circle.shape).isEqualTo(ThumbnailShape.CIRCLE)
        assertThat(circle.cornerRadius).isEqualTo(24.dp)

        val rounded = checkNotNull(tokens(
            StyleCompactPlayer(
                thumbnail = StyleThumbnail(shape = ThumbnailShape.ROUNDED, cornerPercent = 25f),
            ),
        ).nowPlaying.compact.compactChrome).thumbnail
        assertThat(rounded.cornerRadius).isEqualTo(12.dp)
    }

    @Test
    fun `thumbnail toggles and rotation resolve to their renderer facts`() {
        val chrome = checkNotNull(tokens(
            StyleCompactPlayer(
                thumbnail = StyleThumbnail(
                    clickTogglesPlayPause = true,
                    showPauseButton = true,
                    rotation = ThumbnailRotation.SLOW,
                ),
            ),
        ).nowPlaying.compact.compactChrome).thumbnail
        assertThat(chrome.clickTogglesPlayPause).isTrue()
        assertThat(chrome.showPauseButton).isTrue()
        assertThat(chrome.degreesPerSecond).isEqualTo(SLOW_THUMBNAIL_ROTATION_DEGREES_PER_SECOND)
        assertThat(SLOW_THUMBNAIL_ROTATION_DEGREES_PER_SECOND).isEqualTo(12f)

        val fast = checkNotNull(tokens(
            StyleCompactPlayer(thumbnail = StyleThumbnail(rotation = ThumbnailRotation.FAST)),
        ).nowPlaying.compact.compactChrome).thumbnail
        assertThat(fast.degreesPerSecond).isEqualTo(FAST_THUMBNAIL_ROTATION_DEGREES_PER_SECOND)
        assertThat(FAST_THUMBNAIL_ROTATION_DEGREES_PER_SECOND).isEqualTo(36f)
    }

    @Test
    fun `seek amounts resolve to milliseconds`() {
        val chrome = checkNotNull(tokens(
            StyleCompactPlayer(seek = StyleSeek(backSeconds = 5, forwardSeconds = 30)),
        ).nowPlaying.compact.compactChrome)

        assertThat(chrome.seek).isEqualTo(ResolvedSeek(backMs = 5_000L, forwardMs = 30_000L))
    }

    @Test
    fun `colour choices resolve roles and custom hex`() {
        val colors = DefaultStyleTokens.colors
        assertThat(resolveStyleColorChoice(StyleColorChoice(StyleColorRole.ON_SURFACE), colors))
            .isEqualTo(colors.onSurface)
        assertThat(resolveStyleColorChoice(StyleColorChoice(StyleColorRole.ON_SURFACE_VARIANT), colors))
            .isEqualTo(colors.onSurfaceVariant)
        assertThat(resolveStyleColorChoice(StyleColorChoice(StyleColorRole.PRIMARY), colors))
            .isEqualTo(colors.primary)
        assertThat(resolveStyleColorChoice(StyleColorChoice(StyleColorRole.SECONDARY), colors))
            .isEqualTo(colors.secondary)
        assertThat(resolveStyleColorChoice(StyleColorChoice(StyleColorRole.TERTIARY), colors))
            .isEqualTo(colors.tertiary)
        assertThat(resolveStyleColorChoice(StyleColorChoice(StyleColorRole.ERROR), colors))
            .isEqualTo(colors.error)
        assertThat(resolveStyleColorChoice(StyleColorChoice(StyleColorRole.CUSTOM, "#112233"), colors))
            .isEqualTo(Color(0xFF112233))
        assertThat(resolveStyleColorChoice(StyleColorChoice(StyleColorRole.CUSTOM, "#80112233"), colors))
            .isEqualTo(Color(0x80112233))

        val chrome = checkNotNull(tokens(
            StyleCompactPlayer(buttonColor = StyleColorChoice(StyleColorRole.TERTIARY)),
        ).nowPlaying.compact.compactChrome)
        assertThat(chrome.buttonColor).isEqualTo(colors.tertiary)
    }

    @Test
    fun `progress colour and inversion resolve per player without touching the defaults`() {
        val document = StyleDocument(
            id = "style-id",
            name = "Style name",
            nowPlaying = StyleNowPlaying(
                compact = StyleCompactPlayer(
                    progress = StyleProgress(
                        appearance = ProgressAppearance.HAIRLINE,
                        heightDp = 2f,
                        color = StyleColorChoice(StyleColorRole.SECONDARY),
                    ),
                ),
                expanded = app.omnisonic.core.model.style.OrientationPair(
                    portrait = app.omnisonic.core.model.style.StyleExpandedPlayer(
                        progress = StyleProgress(
                            appearance = ProgressAppearance.SLIDER,
                            heightDp = 4f,
                            showRemainingTime = true,
                            invertColors = true,
                        ),
                    ),
                    landscape = app.omnisonic.core.model.style.StyleExpandedPlayer(),
                ),
            ),
        )
        val resolved = StyleTokenResolver.resolve(document)
        val colors = resolved.colors

        assertThat(resolved.nowPlaying.compact.progress.activeColor).isEqualTo(colors.secondary)
        assertThat(resolved.nowPlaying.compact.progress.trackColor).isEqualTo(colors.progressTrack)
        assertThat(resolved.nowPlaying.expanded.portrait.progress.trackColor)
            .isEqualTo(colors.progressActive)
        assertThat(resolved.nowPlaying.expanded.portrait.progress.activeColor)
            .isEqualTo(colors.progressTrack)
        assertThat(resolved.nowPlaying.expanded.landscape.progress.trackColor)
            .isEqualTo(colors.progressTrack)
        assertThat(resolved.nowPlaying.expanded.landscape.progress.activeColor)
            .isEqualTo(colors.progressActive)

        val inverted = tokens(
            StyleCompactPlayer(
                progress = StyleProgress(
                    appearance = ProgressAppearance.HAIRLINE,
                    heightDp = 2f,
                    color = StyleColorChoice(StyleColorRole.PRIMARY),
                    invertColors = true,
                ),
            ),
        ).colors
        val compactInverted = tokens(
            StyleCompactPlayer(
                progress = StyleProgress(
                    appearance = ProgressAppearance.HAIRLINE,
                    heightDp = 2f,
                    color = StyleColorChoice(StyleColorRole.PRIMARY),
                    invertColors = true,
                ),
            ),
        ).nowPlaying.compact.progress
        assertThat(compactInverted.trackColor).isEqualTo(inverted.primary)
        assertThat(compactInverted.activeColor).isEqualTo(inverted.progressTrack)
    }

    @Test
    fun `renderer capabilities report supported and unsupported families honestly`() {
        val default = checkNotNull(
            resolveNowPlayingLayout(StyleNowPlaying()).compact.compactChrome,
        ).capabilities
        assertThat(default.floatingSurface).isFalse()
        assertThat(default.floatingProtection).isFalse()
        assertThat(default.floatingShadow).isFalse()
        assertThat(default.thumbnailRotation).isTrue()
        assertThat(default.animatedArtwork).isFalse()
        assertThat(default.adaptivePrimaryColor).isFalse()
        assertThat(default.swipeToSkip).isFalse()
        assertThat(default.progressBuffer).isFalse()

        val supplied = CompactPlayerCapabilities(
            floatingSurface = true,
            floatingProtection = true,
            floatingShadow = true,
            thumbnailRotation = false,
            animatedArtwork = true,
            adaptivePrimaryColor = true,
            swipeToSkip = true,
            progressBuffer = true,
        )
        val resolved = checkNotNull(
            resolveNowPlayingLayout(
                StyleNowPlaying(),
                capabilities = supplied,
            ).compact.compactChrome,
        )
        assertThat(resolved.capabilities).isEqualTo(supplied)
        assertThat(
            resolveNowPlayingLayout(StyleNowPlaying(), capabilities = supplied)
                .expanded.portrait.compactChrome,
        ).isNull()
    }

    @Test
    fun `a literal v1 document migrates and resolves exactly like its v2 equivalent`() {
        val v1 = """
            {
              "schemaVersion": 1,
              "id": "style-v1",
              "name": "Legacy style",
              "app": {},
              "home": {},
              "pages": {},
              "nowPlaying": {
                "compact": {
                  "blocks": [{"kind": "CONTROLS"}],
                  "buttons": [{"action": "PLAY_PAUSE"}],
                  "progress": {"appearance": "HAIRLINE", "heightDp": 2, "showRemainingTime": false}
                }
              }
            }
        """.trimIndent()
        val migrated = StyleMigrator().migrate(v1)
        assertThat(migrated).isInstanceOf(StyleMigrationResult.Migrated::class.java)
        val migratedText = (migrated as StyleMigrationResult.Migrated).text
        val decoded = StyleDecoder.decode(migratedText) as StyleDecodeResult.Decoded
        assertThat(decoded.warnings).isEmpty()
        val direct = StyleDocument(
            id = "style-v1",
            name = "Legacy style",
            nowPlaying = StyleNowPlaying(
                compact = StyleCompactPlayer(
                    blocks = decoded.document.nowPlaying.compact.blocks,
                    buttons = decoded.document.nowPlaying.compact.buttons,
                    progress = StyleProgress(
                        appearance = ProgressAppearance.HAIRLINE,
                        heightDp = 2f,
                        showRemainingTime = false,
                    ),
                ),
            ),
        )

        assertThat(StyleTokenResolver.resolve(decoded.document))
            .isEqualTo(StyleTokenResolver.resolve(direct))
    }
}
