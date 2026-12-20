package app.omnisonic.shell

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextRange
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleTextBlock
import app.omnisonic.core.model.style.StyleTextBlocks
import app.omnisonic.core.model.style.StyleTemplatePlaceholder
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import app.omnisonic.feature.settings.styleeditor.StyleEditorCommandKind
import app.omnisonic.feature.settings.styleeditor.StyleEditorNowPlayingCard
import app.omnisonic.feature.settings.styleeditor.StyleEditorPlayerSurface
import app.omnisonic.feature.settings.styleeditor.StyleEditorTextSlot
import app.omnisonic.style.OmnisonicTheme
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T8B-01: the caret-aware editor through the real graph — real
 * [StyleEditorNowPlayingCard] → `StyleEditorViewModel.insertTemplatePlaceholder`
 * → `StyleEditorCommands.insertTemplatePlaceholderAtCaret` → coordinator →
 * repository → session Undo. Unlike `StyleEditorTemplateCaretTest`, nothing
 * here re-implements the committed text mutation.
 *
 * The one window this deliberately does not test is an external write between
 * the editor's observation and the click (`activeEditTarget()` rereads the
 * revision): that is T8R-F2 / T5R-A4 and stays out of scope.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class StyleEditorTemplateGraphTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val styleId = "template-graph"

    private fun document() = StyleDocument(
        id = styleId,
        name = "Template Graph",
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(
                text = StyleTextBlocks(
                    title = StyleTextBlock(template = "Hello %title% world"),
                    subtitle = StyleTextBlock(template = "%artist%"),
                ),
            ),
        ),
    )

    private fun graph(
        replace: (temp: File, target: File) -> Boolean = { temp, target -> temp.renameTo(target) },
    ): StyleEditorTestGraph {
        val graph = testStyleEditorGraph("template-graph-$styleId", replace = replace)
        // Seed the user style by writing its file directly, so the replace seam
        // observes only the editor's own commits.
        val written = StyleWriter.write(document()) as StyleWriteResult.Written
        graph.stylesDir.mkdirs()
        File(graph.stylesDir, "$styleId.json").writeText(written.text, Charsets.UTF_8)
        runBlocking { graph.store.switch(styleId) }
        return graph
    }

    private fun setCard(graph: StyleEditorTestGraph) {
        composeRule.setContent {
            val state by graph.viewModel.nowPlayingState.collectAsState()
            OmnisonicTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    StyleEditorNowPlayingCard(
                        state = state,
                        onSelectSurface = {},
                        onMoveBlock = { _, _ -> },
                        onSetBlockVisible = { _, _ -> },
                        onInsertBlock = { _: NowPlayingBlockKind -> },
                        onResetBlock = { _: NowPlayingBlockKind -> },
                        onResetButton = {},
                        onInsertPlaceholder = { slot, caret, placeholder ->
                            graph.viewModel.insertTemplatePlaceholder(
                                state.surface,
                                slot,
                                caret,
                                placeholder,
                            )
                        },
                    )
                }
            }
        }
        composeRule.waitForEditorState {
            graph.viewModel.nowPlayingState.value.activeId == styleId
        }
        composeRule.waitForIdle()
    }

    private fun stored(): StyleDocument =
        (graphRepository.read(styleId) as StyleReadResult.Loaded).document

    private lateinit var graphRepository: app.omnisonic.core.data.style.StyleRepository

    private fun titleTemplate(): String =
        stored().nowPlaying.compact.text.title.template

    private fun selection(description: String): TextRange? =
        composeRule.onNodeWithContentDescription(description)
            .fetchSemanticsNode()
            .config[SemanticsProperties.TextSelectionRange]

    private fun select(description: String, start: Int, end: Int) {
        composeRule.onNodeWithContentDescription(description)
            .performSemanticsAction(SemanticsActions.SetSelection) { it(start, end, false) }
    }

    @Test
    fun aNonEmptySelectionCollapsesToItsEndForTheCommit() {
        val graph = graph()
        graphRepository = graph.repository
        setCard(graph)

        // Select "Hello"; the caret collapses to the selection's max, not min.
        select("Title", 0, 5)
        composeRule.onNodeWithContentDescription("Insert %album% into Title").performClick()
        composeRule.waitForEditorState {
            titleTemplate() == "Hello%album% %title% world"
        }
        composeRule.waitForIdle()

        assertThat(titleTemplate()).isEqualTo("Hello%album% %title% world")
        assertThat(selection("Title")).isEqualTo(TextRange(5 + "%album%".length))
        composeRule.onNodeWithText("Hello%album% %title% world").assertExists()
        assertThat(graph.viewModel.hubState.value.undoAvailable).isTrue()
    }

    @Test
    fun theCommittedTextAndUndoAppearOnlyAfterTheWriteLands() {
        var replaces = 0
        var templateAtWrite: String? = null
        var undoAtWrite: Boolean? = null
        lateinit var graph: StyleEditorTestGraph

        // The repository replace seam runs inside the commit, before the ViewModel
        // observes the new revision: this is the pre-commit state a repaint would
        // show if the caret/text were advanced without a write.
        graph = graph(
            replace = { temp, target ->
                replaces += 1
                templateAtWrite = graph.viewModel.nowPlayingState.value.textSlots
                    .first { it.slot == StyleEditorTextSlot.TEXT_TITLE }.template
                undoAtWrite = graph.viewModel.hubState.value.undoAvailable
                temp.renameTo(target)
            },
        )
        graphRepository = graph.repository
        setCard(graph)

        select("Title", 5, 5)
        composeRule.onNodeWithContentDescription("Insert %album% into Title").performClick()
        composeRule.waitForEditorState {
            titleTemplate() == "Hello%album% %title% world"
        }
        composeRule.waitForIdle()

        assertThat(replaces).isEqualTo(1)
        // At the write boundary the editor still shows the old template and the
        // session has no entry; both land only with the committed result.
        assertThat(templateAtWrite).isEqualTo("Hello %title% world")
        assertThat(undoAtWrite).isFalse()
        assertThat(selection("Title")).isEqualTo(TextRange(5 + "%album%".length))
        assertThat(graph.viewModel.hubState.value.undoAvailable).isTrue()
    }

    @Test
    fun aSplitTokenInsertIsRejectedThroughTheWholeGraph() {
        var replaces = 0
        val graph = graph(
            replace = { temp, target ->
                replaces += 1
                temp.renameTo(target)
            },
        )
        graphRepository = graph.repository
        setCard(graph)

        // "%title%" starts at index 6; inserting at 8 splits the token.
        select("Title", 8, 8)
        composeRule.onNodeWithContentDescription("Insert %album% into Title").performClick()
        composeRule.waitForEditorState {
            graph.viewModel.templateInsertFailureFlow.value != null
        }
        composeRule.waitForIdle()

        val failure = graph.viewModel.templateInsertFailureFlow.value
        assertThat(failure?.kind).isEqualTo(StyleEditorCommandKind.INSERT_TEMPLATE)
        assertThat(failure?.message).isNotEmpty()
        assertThat(replaces).isEqualTo(0)
        assertThat(titleTemplate()).isEqualTo("Hello %title% world")
        assertThat(selection("Title")).isEqualTo(TextRange(8))
        assertThat(graph.viewModel.hubState.value.undoAvailable).isFalse()
        composeRule.onNodeWithText("Hello %title% world").assertExists()
    }

    @Test
    fun aSecondActivationWhileTheFirstIsPendingWritesOnce() {
        var replaces = 0
        lateinit var graph: StyleEditorTestGraph
        graph = graph(
            replace = { temp, target ->
                replaces += 1
                // A second Insert activation arriving while the first commit is
                // still in flight must be ignored by templateInsertPending.
                graph.viewModel.insertTemplatePlaceholder(
                    StyleEditorPlayerSurface.COMPACT,
                    StyleEditorTextSlot.TEXT_TITLE,
                    0,
                    StyleTemplatePlaceholder.ALBUM,
                )
                temp.renameTo(target)
            },
        )
        graphRepository = graph.repository
        setCard(graph)

        select("Title", 5, 5)
        composeRule.onNodeWithContentDescription("Insert %album% into Title").performClick()
        composeRule.waitForEditorState {
            titleTemplate() == "Hello%album% %title% world"
        }
        composeRule.waitForIdle()

        assertThat(replaces).isEqualTo(1)
        assertThat(titleTemplate()).isEqualTo("Hello%album% %title% world")
        assertThat(selection("Title")).isEqualTo(TextRange(5 + "%album%".length))
        assertThat(graph.viewModel.hubState.value.undoAvailable).isTrue()

        // Exactly one Undo entry: a single undo returns the original template.
        composeRule.runOnIdle { graph.viewModel.undo() }
        composeRule.waitForEditorState {
            titleTemplate() == "Hello %title% world"
        }
        composeRule.waitForIdle()
        assertThat(graph.viewModel.hubState.value.undoAvailable).isFalse()
    }

    @Test
    fun aFailedWriteLeavesTheTextCaretAndUndoUnchanged() {
        var replaces = 0
        val graph = graph(
            replace = { _, _ ->
                replaces += 1
                false
            },
        )
        graphRepository = graph.repository
        setCard(graph)

        select("Title", 5, 5)
        composeRule.onNodeWithContentDescription("Insert %album% into Title").performClick()
        composeRule.waitForEditorState {
            graph.viewModel.templateInsertFailureFlow.value != null
        }
        composeRule.waitForIdle()

        val failure = graph.viewModel.templateInsertFailureFlow.value
        assertThat(failure?.kind).isEqualTo(StyleEditorCommandKind.INSERT_TEMPLATE)
        assertThat(replaces).isEqualTo(1)
        assertThat(titleTemplate()).isEqualTo("Hello %title% world")
        // The optimistic caret is rolled back to where the insert was attempted.
        assertThat(selection("Title")).isEqualTo(TextRange(5))
        assertThat(graph.viewModel.hubState.value.undoAvailable).isFalse()
        composeRule.onNodeWithText("Hello %title% world").assertExists()
    }
}
