package app.omnisonic.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.feature.settings.styleeditor.StyleEditorNowPlayingCard
import app.omnisonic.style.OmnisonicTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T8F2-L01: at 320 dp width with font scale 2.0 every block-row action must stay
 * inside the viewport, not be clipped by the row, and remain clickable. The
 * card is the production composable over the real editor graph; only the
 * container width and density are test-owned.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp")
class StyleEditorNowPlayingNarrowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun blockLabel(kind: NowPlayingBlockKind): String = when (kind) {
        NowPlayingBlockKind.ARTWORK -> "Artwork"
        NowPlayingBlockKind.TITLE -> "Title"
        NowPlayingBlockKind.SUBTITLE -> "Subtitle"
        NowPlayingBlockKind.PROGRESS -> "Progress"
        NowPlayingBlockKind.CONTROLS -> "Controls"
        NowPlayingBlockKind.QUEUE -> "Queue"
        NowPlayingBlockKind.LYRICS -> "Lyrics"
    }

    @Test
    fun everyBlockRowActionStaysInsideTheViewportAtNarrowWidthAndLargeFont() {
        val editor = testStyleEditorGraph("narrow")
        val width = 320.dp
        composeRule.setContent {
            val state by editor.viewModel.nowPlayingState.collectAsState()
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 2f),
            ) {
                OmnisonicTheme {
                    Column(
                        modifier = Modifier
                            .width(width)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        StyleEditorNowPlayingCard(
                            state = state,
                            onSelectSurface = {},
                            onMoveBlock = { _, _ -> },
                            onSetBlockVisible = { _, _ -> },
                            onInsertBlock = {},
                            onResetBlock = {},
                            onResetButton = {},
                            onInsertPlaceholder = { _, _, _ -> },
                        )
                    }
                }
            }
        }
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.activeId != null
        }
        composeRule.waitForIdle()

        val state = editor.viewModel.nowPlayingState.value
        assertThat(state.blocks).isNotEmpty()
        fun assertInside(description: String) {
            val bounds = composeRule.onNodeWithContentDescription(description)
                .performScrollTo()
                .getBoundsInRoot()
            assertThat(bounds.left).isAtLeast(0.dp)
            assertThat(bounds.right).isAtMost(width)
        }

        state.blocks.forEach { row ->
            val label = blockLabel(row.kind)
            assertInside("Move $label up")
            assertInside("Move $label down")
            if (row.canHide) assertInside("Hide $label")
        }
        composeRule.onNodeWithContentDescription("Hide Artwork").assertHasClickAction()
    }
}
