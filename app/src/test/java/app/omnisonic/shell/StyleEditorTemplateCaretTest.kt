package app.omnisonic.shell

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextRange
import app.omnisonic.feature.settings.styleeditor.StyleEditorCommandFailure
import app.omnisonic.feature.settings.styleeditor.StyleEditorCommandKind
import app.omnisonic.feature.settings.styleeditor.StyleEditorNowPlayingCard
import app.omnisonic.feature.settings.styleeditor.StyleEditorNowPlayingState
import app.omnisonic.feature.settings.styleeditor.StyleEditorPlayerSurface
import app.omnisonic.feature.settings.styleeditor.StyleEditorTextSlot
import app.omnisonic.feature.settings.styleeditor.StyleEditorTextSlotRow
import app.omnisonic.style.OmnisonicTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TODO 8b T8B-01: the real editor card keeps a caret per template slot and the
 * Insert button uses it. The host callback here performs the committed edit's
 * visible effect (the repository write itself is covered by
 * `StyleEditorCommandsTest`/`StyleEditorNowPlayingViewModelTest`), so the
 * assertions are on the editor's text and selection state, not on a second
 * insertion implementation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class StyleEditorTemplateCaretTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun titleRow(template: String) =
        StyleEditorTextSlotRow(StyleEditorTextSlot.TEXT_TITLE, template)

    private fun subtitleRow(template: String) =
        StyleEditorTextSlotRow(StyleEditorTextSlot.TEXT_SUBTITLE, template)

    private fun card(
        state: () -> StyleEditorNowPlayingState,
        onState: (StyleEditorNowPlayingState) -> Unit,
        onInsert: (StyleEditorTextSlot, Int, String) -> Unit = { _, _, _ -> },
        rejectInsert: () -> Boolean = { false },
    ) {
        composeRule.setContent {
            OmnisonicTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    StyleEditorNowPlayingCard(
                        state = state(),
                        onSelectSurface = { surface ->
                            onState(state().copy(surface = surface))
                        },
                        onMoveBlock = { _, _ -> },
                        onSetBlockVisible = { _, _ -> },
                        onInsertBlock = {},
                        onResetBlock = {},
                        onResetButton = {},
                        onInsertPlaceholder = { slot, caret, placeholder ->
                            onInsert(slot, caret, placeholder.token)
                            val current = state()
                            if (rejectInsert()) {
                                onState(
                                    current.copy(
                                        failure = StyleEditorCommandFailure(
                                            kind = StyleEditorCommandKind.INSERT_TEMPLATE,
                                            styleId = "style",
                                            message = "the token would split an existing token",
                                        ),
                                    ),
                                )
                            } else {
                                val row = current.textSlots.first { it.slot == slot }
                                onState(
                                    current.copy(
                                        textSlots = current.textSlots.map {
                                            if (it.slot == slot) {
                                                it.copy(
                                                    template = row.template.substring(0, caret) +
                                                        placeholder.token +
                                                        row.template.substring(caret),
                                                )
                                            } else {
                                                it
                                            }
                                        },
                                    ),
                                )
                            }
                        },
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun selectionOf(description: String): TextRange? =
        composeRule.onNodeWithContentDescription(description)
            .fetchSemanticsNode()
            .config[SemanticsProperties.TextSelectionRange]

    @Test
    fun insertionUsesTheCaretAndRestoresItAfterTheCommittedWrite() {
        var state by mutableStateOf(
            StyleEditorNowPlayingState(
                activeId = "style",
                surface = StyleEditorPlayerSurface.COMPACT,
                textSlots = listOf(titleRow("Hello world")),
            ),
        )
        val carets = mutableListOf<Int>()
        card(
            state = { state },
            onState = { state = it },
            onInsert = { _, caret, _ -> carets += caret },
        )

        composeRule.onNodeWithContentDescription("Title")
            .performSemanticsAction(SemanticsActions.SetSelection) { it(5, 5, false) }
        assertThat(selectionOf("Title")).isEqualTo(TextRange(5))

        composeRule.onNodeWithContentDescription("Insert %artist% into Title").performClick()
        composeRule.waitForIdle()

        assertThat(carets).containsExactly(5)
        composeRule.onNodeWithText("Hello%artist% world").assertExists()
        // Caret restored to insertAt + "%artist%".length.
        assertThat(selectionOf("Title")).isEqualTo(TextRange(5 + "%artist%".length))

        // A second insert without moving the caret lands after the first token,
        // which is only possible if the caret was restored.
        composeRule.onNodeWithContentDescription("Insert %title% into Title").performClick()
        composeRule.waitForIdle()
        assertThat(carets).containsExactly(5, 5 + "%artist%".length).inOrder()
        composeRule.onNodeWithText("Hello%artist%%title% world").assertExists()
    }

    @Test
    fun surfaceSwitchDoesNotTransferAnotherSlotsCaret() {
        var state by mutableStateOf(
            StyleEditorNowPlayingState(
                activeId = "style",
                surface = StyleEditorPlayerSurface.COMPACT,
                textSlots = listOf(titleRow("Hello world"), subtitleRow("%artist%")),
            ),
        )
        card(state = { state }, onState = { state = it })

        composeRule.onNodeWithContentDescription("Title")
            .performSemanticsAction(SemanticsActions.SetSelection) { it(5, 5, false) }
        assertThat(selectionOf("Title")).isEqualTo(TextRange(5))

        composeRule.onNodeWithContentDescription("Player: Expanded, portrait").performClick()
        composeRule.waitForIdle()
        // The expanded surface starts each field at its own end.
        assertThat(selectionOf("Title")).isEqualTo(TextRange("Hello world".length))

        composeRule.onNodeWithContentDescription("Player: Compact").performClick()
        composeRule.waitForIdle()
        assertThat(selectionOf("Title")).isEqualTo(TextRange("Hello world".length))
    }

    @Test
    fun aRejectedInsertLeavesTextAndCaretUnchanged() {
        var state by mutableStateOf(
            StyleEditorNowPlayingState(
                activeId = "style",
                surface = StyleEditorPlayerSurface.COMPACT,
                textSlots = listOf(titleRow("Hello world")),
            ),
        )
        card(
            state = { state },
            onState = { state = it },
            rejectInsert = { true },
        )

        composeRule.onNodeWithContentDescription("Title")
            .performSemanticsAction(SemanticsActions.SetSelection) { it(5, 5, false) }
        composeRule.onNodeWithContentDescription("Insert %artist% into Title").performClick()
        composeRule.waitForIdle()

        // The host reported a rejected write without changing the template, so
        // the optimistic caret is rolled back and nothing else moved.
        composeRule.onNodeWithText("Hello world").assertExists()
        assertThat(selectionOf("Title")).isEqualTo(TextRange(5))
    }
}
