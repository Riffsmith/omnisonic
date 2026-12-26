package app.omnisonic.shell

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.ControlButtonStyle
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.PlayerActionRegistry
import app.omnisonic.feature.library.ui.NowPlayingButtonSlots
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.ResolvedControlButton
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TODO 8c twin audit: every supported action (D-89) dispatches from its ordered
 * slot and from the "More actions" overflow, both paths through the same
 * production callback, and STOP never dispatches before its confirmation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class NowPlayingButtonSlotsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val supported = PlayerActionRegistry.SUPPORTED_ACTIONS
        .filter { it != PlayerAction.NONE }

    private val labels = mapOf(
        PlayerAction.PLAY_PAUSE to "Play or pause",
        PlayerAction.PREVIOUS to "Previous",
        PlayerAction.NEXT to "Next",
        PlayerAction.SHUFFLE to "Shuffle",
        PlayerAction.REPEAT to "Repeat",
        PlayerAction.SEEK_BACK_10 to "Seek back 10 seconds",
        PlayerAction.SEEK_FORWARD_10 to "Seek forward 10 seconds",
        PlayerAction.OPEN_QUEUE to "Queue",
        PlayerAction.OPEN_LYRICS to "Lyrics",
        PlayerAction.STOP to "Stop and clear queue",
    )

    private fun slots(
        buttons: List<ResolvedControlButton>,
        overflow: List<PlayerAction>,
        dispatch: (PlayerAction) -> Unit,
    ) {
        composeRule.setContent {
            OmnisonicTheme {
                NowPlayingButtonSlots(
                    buttons = buttons,
                    onAction = dispatch,
                    isPlaying = true,
                    overflowActions = overflow,
                )
            }
        }
    }

    private fun slot(action: PlayerAction, style: ControlButtonStyle = ControlButtonStyle.DEFAULT) =
        ResolvedControlButton(action = action, style = style, size = 48.dp)

    private fun confirmStop() {
        composeRule.onNodeWithText("Stop and clear queue").performClick()
    }

    @Test
    fun `every supported action dispatches from its visible slot`() {
        val dispatched = mutableListOf<PlayerAction>()
        val styles = ControlButtonStyle.entries
        slots(
            buttons = supported.mapIndexed { index, action -> slot(action, styles[index % styles.size]) },
            overflow = emptyList(),
            dispatch = { dispatched += it },
        )

        for (action in supported) {
            val label = labels.getValue(action)
            composeRule.onAllNodesWithContentDescription(label).onFirst()
                .performSemanticsAction(SemanticsActions.OnClick)
            if (action == PlayerAction.STOP) confirmStop()
        }

        assertThat(dispatched).containsExactlyElementsIn(supported).inOrder()
    }

    @Test
    fun `every supported action dispatches from the overflow`() {
        val dispatched = mutableListOf<PlayerAction>()
        slots(buttons = emptyList(), overflow = supported, dispatch = { dispatched += it })

        for (action in supported) {
            composeRule.onNodeWithContentDescription("More actions").performClick()
            composeRule.onNodeWithText(labels.getValue(action)).performClick()
            if (action == PlayerAction.STOP) confirmStop()
        }

        assertThat(dispatched).containsExactlyElementsIn(supported).inOrder()
    }

    @Test
    fun `stop asks before clearing the queue`() {
        val dispatched = mutableListOf<PlayerAction>()
        slots(buttons = listOf(slot(PlayerAction.STOP)), overflow = emptyList(), dispatch = { dispatched += it })

        composeRule.onNodeWithContentDescription("Stop and clear queue").performClick()
        assertThat(dispatched).isEmpty()

        composeRule.onNodeWithText("Cancel").performClick()
        assertThat(dispatched).isEmpty()

        composeRule.onNodeWithContentDescription("Stop and clear queue").performClick()
        confirmStop()

        assertThat(dispatched).containsExactly(PlayerAction.STOP)
    }

    @Test
    fun `a NONE slot renders nothing and an empty composition renders no overflow`() {
        val dispatched = mutableListOf<PlayerAction>()
        slots(
            buttons = listOf(slot(PlayerAction.NONE)),
            overflow = emptyList(),
            dispatch = { dispatched += it },
        )

        composeRule.onNodeWithContentDescription("More actions").assertDoesNotExist()
        for (label in labels.values) {
            composeRule.onAllNodesWithContentDescription(label).assertCountEquals(0)
        }
        assertThat(dispatched).isEmpty()
    }

    @Test
    fun `custom seek amounts are stated in the labels instead of ten seconds`() {
        composeRule.setContent {
            OmnisonicTheme {
                NowPlayingButtonSlots(
                    buttons = listOf(
                        slot(PlayerAction.SEEK_BACK_10),
                        slot(PlayerAction.SEEK_FORWARD_10),
                    ),
                    onAction = {},
                    overflowActions = emptyList(),
                    seekBackSeconds = 15,
                    seekForwardSeconds = 30,
                )
            }
        }

        composeRule.onNodeWithContentDescription("Seek back 15 seconds").assertExists()
        composeRule.onNodeWithContentDescription("Seek forward 30 seconds").assertExists()
        composeRule.onAllNodesWithContentDescription("Seek back 10 seconds").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Seek forward 10 seconds").assertCountEquals(0)
    }

    @Test
    fun `the overflow only offers actions without a visible slot`() {
        slots(
            buttons = listOf(slot(PlayerAction.NEXT)),
            overflow = supported,
            dispatch = {},
        )

        composeRule.onNodeWithContentDescription("More actions").performClick()

        composeRule.onAllNodesWithText("Next").assertCountEquals(0)
        composeRule.onAllNodesWithText("Previous").assertCountEquals(1)
        composeRule.onAllNodesWithText("Shuffle").assertCountEquals(1)
    }
}
