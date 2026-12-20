package app.omnisonic.shell

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.model.style.CornerRoundness
import app.omnisonic.feature.settings.R
import app.omnisonic.feature.settings.styleeditor.StyleEditorViewModel
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D-118 Q17 on a real Activity lifecycle: the Undo stack belongs to the editor
 * ViewModel scoped to the `styleEditor` back stack entry, so a configuration
 * change (Activity recreation) keeps it. [StyleEditorHostActivity] owns its
 * Content, so `recreate()` re-runs `onCreate`, restores the route and resolves
 * the retained ViewModel rather than building a fresh session.
 *
 * Process death is a new application session, not an Activity recreation: the
 * fresh-session case below pins that nothing persisted the stack, and a real
 * process kill remains [UNKNOWN device].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StyleEditorSessionLifecycleTest {

    private val graph = testStyleEditorGraph("session-lifecycle")

    init {
        StyleEditorHostActivity.newViewModel = {
            StyleEditorViewModel(
                graph.store,
                graph.tokenSource,
                graph.repository,
                graph.coordinator,
            )
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<StyleEditorHostActivity>()

    private fun undoLabel(): String =
        composeRule.activity.getString(R.string.style_editor_applied_undo)

    @Test
    fun aCommittedEditAndItsUndoEntrySurviveActivityRecreation() {
        val editor = checkNotNull(StyleEditorHostActivity.probe)
        composeRule.waitUntil(5_000) { editor.appearanceState.value.revision != null }
        composeRule.runOnIdle { editor.setCornerScale(CornerRoundness.EXTRA_LARGE) }
        composeRule.waitUntil(5_000) { editor.hubState.value.undoAvailable }
        val activeId = checkNotNull(editor.appearanceState.value.activeId)
        composeRule.onNodeWithText(undoLabel()).assertExists()

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()

        // A configuration change restored the route entry, so the retained
        // ViewModel and its Undo entry are still there; a fresh session here
        // would be the process-death behaviour D-118 rejects for rotation.
        val recreated = checkNotNull(StyleEditorHostActivity.probe)
        assertThat(recreated).isSameInstanceAs(editor)
        assertThat(recreated.hubState.value.undoAvailable).isTrue()
        composeRule.onNodeWithText(undoLabel()).assertExists()

        composeRule.onNodeWithText(undoLabel()).performClick()
        composeRule.waitUntil(5_000) { !recreated.hubState.value.undoAvailable }
        val restored = graph.repository.read(activeId) as StyleReadResult.Loaded
        assertThat(restored.document.app.cornerScale).isEqualTo(CornerRoundness.DEFAULT)
    }

    @Test
    fun aNewSessionStartsWithNoUndoEntries() {
        val editor = checkNotNull(StyleEditorHostActivity.probe)
        composeRule.waitUntil(5_000) { editor.appearanceState.value.revision != null }
        composeRule.runOnIdle { editor.setCornerScale(CornerRoundness.EXTRA_LARGE) }
        composeRule.waitUntil(5_000) { editor.hubState.value.undoAvailable }

        // A new process builds a new editor session over the same stored style:
        // nothing persisted the Undo stack.
        val fresh = StyleEditorViewModel(
            graph.store,
            graph.tokenSource,
            graph.repository,
            graph.coordinator,
        )

        assertThat(fresh.hubState.value.undoAvailable).isFalse()
    }
}
