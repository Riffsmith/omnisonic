package app.omnisonic.shell

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.omnisonic.feature.library.nowplaying.NowPlayingEntry
import app.omnisonic.feature.library.nowplaying.NowPlayingUiState
import app.omnisonic.feature.library.ui.NowPlayingScreen
import app.omnisonic.style.DefaultBackdropStacks
import app.omnisonic.style.DefaultStyleTokens
import app.omnisonic.style.OmnisonicTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * T8E1-D01 / D-120: the production player screen is the full-window host. Its
 * backdrop paints to every edge of the bounds it is given (so `FULL_SCREEN`
 * reaches the window edges), while the interactive content keeps the
 * safe-drawing inset itself. The shell no longer supplies that inset to the
 * player destination (`ShellContentInset`).
 *
 * Physical system-bar geometry on API 29/31/34/35 stays `[UNKNOWN device]`:
 * Robolectric has no real window insets, so this test injects the inset the
 * platform would supply.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NowPlayingHostInsetsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun state() = NowPlayingUiState(
        entry = NowPlayingEntry(
            queueItemId = 7,
            title = "Night Ride",
            artistName = "The Late Shift",
            cover = null,
        ),
        isPlaying = true,
        positionMs = 61_000L,
        durationMs = 200_000L,
    )

    private fun frame(): Bitmap {
        val root = composeRule.onRoot().fetchSemanticsNode()
        val bitmap = Bitmap.createBitmap(root.size.width, root.size.height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread {
            composeRule.activity.window.decorView.draw(AndroidCanvas(bitmap))
        }
        return bitmap
    }

    @Test
    fun theBackdropFillsTheHostWhileTheContentConsumesTheSafeInset() {
        val tokens = DefaultStyleTokens.copy(
            effects = DefaultStyleTokens.effects.copy(
                backdropStack = DefaultBackdropStacks.FULL_BAR,
            ),
        )
        var insets by mutableStateOf(WindowInsets(0.dp, 40.dp, 0.dp, 60.dp))
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens) {
                Box(Modifier.size(320.dp).testTag("host")) {
                    NowPlayingScreen(
                        state = state(),
                        onTogglePlayPause = {},
                        onNext = {},
                        onPrevious = {},
                        onSeek = {},
                        onToggleShuffle = {},
                        onCycleRepeat = {},
                        onCollapse = {},
                        onOpenQueue = {},
                        onOpenLibrary = {},
                        contentInsets = insets,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val density = composeRule.density.density
        val host = composeRule.onNodeWithTag("host").fetchSemanticsNode().boundsInRoot
        val collapse = composeRule
            .onNodeWithContentDescription("Collapse player")
            .fetchSemanticsNode().boundsInRoot

        // Inset consumed: the fixed top bar starts below the injected status bar.
        assertThat(collapse.top).isAtLeast(host.top + 40f * density)
        // The backdrop under it is the full-bleed base, not a padded sibling.
        val corner = Color(frame().getPixel(host.left.toInt() + 2, host.top.toInt() + 2))
        assertThat(corner).isEqualTo(DefaultStyleTokens.colors.surface)

        // Dropping the inset moves the content without shrinking the backdrop.
        composeRule.runOnIdle { insets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp) }
        composeRule.waitForIdle()
        val flush = composeRule
            .onNodeWithContentDescription("Collapse player")
            .fetchSemanticsNode().boundsInRoot
        assertThat(collapse.top - flush.top).isWithin(0.5f).of(40f * density)
        val stillFull = Color(frame().getPixel(host.left.toInt() + 2, host.top.toInt() + 2))
        assertThat(stillFull).isEqualTo(DefaultStyleTokens.colors.surface)
    }

    @Test
    fun theEmptyPlayerKeepsTheSameInsetContract() {
        var insets by mutableStateOf(WindowInsets(0.dp, 32.dp, 0.dp, 0.dp))
        composeRule.setContent {
            OmnisonicTheme {
                Box(Modifier.size(320.dp).testTag("host")) {
                    NowPlayingScreen(
                        state = NowPlayingUiState(),
                        onTogglePlayPause = {},
                        onNext = {},
                        onPrevious = {},
                        onSeek = {},
                        onToggleShuffle = {},
                        onCycleRepeat = {},
                        onCollapse = {},
                        onOpenQueue = {},
                        onOpenLibrary = {},
                        contentInsets = insets,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val title = composeRule
            .onNodeWithText("Nothing playing yet")
            .fetchSemanticsNode().boundsInRoot

        composeRule.runOnIdle { insets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp) }
        composeRule.waitForIdle()
        val flushTitle = composeRule
            .onNodeWithText("Nothing playing yet")
            .fetchSemanticsNode().boundsInRoot
        // The empty column is centred in the inset content box, so a 32 dp top
        // inset moves it by half; without the inset the two bounds are equal.
        assertThat(title.top - flushTitle.top).isWithin(0.5f)
            .of(16f * composeRule.density.density)
    }
}
