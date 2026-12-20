package app.omnisonic.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.omnisonic.feature.library.miniplayer.MiniPlayerUiState
import app.omnisonic.feature.library.nowplaying.NowPlayingEntry
import app.omnisonic.feature.library.ui.MiniPlayerBar
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.ObservableStyleTokenSource
import app.omnisonic.style.StyleTokens
import app.omnisonic.style.rememberSwipeZoneRegistry
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Roborazzi goldens for the mini-player bar's resting states (D-14). Record
 * deliberately with `:app:recordRoborazziDebug`; plain `test` does not verify
 * them — use `:app:verifyRoborazziDebug` to compare (R-25).
 *
 * The "expanded transition" has no separate resting frame to capture: the
 * settle animation runs before the shell swaps the bar for the now-playing
 * route, whose golden (`now_playing_portrait.png`) is the expanded state.
 * The theme comes from the production source (D-105).
 */
@RunWith(RobolectricTestRunner::class)
@HiltAndroidTest
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiniPlayerGoldenTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @get:Rule
    val composeRule = createComposeRule()

    @Inject
    lateinit var styleTokenSource: ObservableStyleTokenSource

    @Before
    fun inject() {
        hiltRule.inject()
    }

    /**
     * The profile load is asynchronous, so `collectAsState(initial = tokens())`
     * can capture the dark fallback on one run and the resolved profile on the
     * next. Await the first resolved emission so the golden is deterministic and
     * shows the resolved theme, not whichever frame won the race.
     */
    private fun resolvedTokens(): StyleTokens = runBlocking { styleTokenSource.tokenFlow.first() }

    private fun setBar(state: MiniPlayerUiState) {
        val tokens = resolvedTokens()
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens) {
                Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    MiniPlayerBar(
                        state = state,
                        swipeZoneRegistry = rememberSwipeZoneRegistry(),
                        onTogglePlayPause = {},
                        onPrevious = {},
                        onNext = {},
                        onExpand = {},
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun miniPlayerBarVisible() {
        setBar(
            MiniPlayerUiState(
                entry = NowPlayingEntry(
                    queueItemId = 7,
                    title = "Night Ride",
                    artistName = "The Late Shift",
                    cover = null,
                ),
                isPlaying = true,
                positionMs = 61_000,
                durationMs = 200_000,
            ),
        )

        composeRule.onRoot().captureRoboImage("src/test/roborazzi/mini_player_bar_visible.png")
    }

    @Test
    fun miniPlayerBarHidden() {
        setBar(MiniPlayerUiState())

        composeRule.onRoot().captureRoboImage("src/test/roborazzi/mini_player_bar_hidden.png")
    }
}
