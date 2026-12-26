package app.omnisonic.shell

import android.content.Context
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import app.omnisonic.feature.settings.R
import app.omnisonic.feature.settings.styleeditor.StyleEditorCompactCard
import app.omnisonic.feature.settings.styleeditor.StyleEditorCompactState
import app.omnisonic.style.CompactPlayerCapabilities
import app.omnisonic.style.OmnisonicTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Capability-gated Compact player editor controls (UI spec 06): unsupported
 * renderer features are visibly disabled with an explanation and never claim
 * to persist a value; rotation is enabled only while the renderer supports it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CompactPlayerCapabilityUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun appContext() = ApplicationProvider.getApplicationContext<Context>()

    private fun setCard(capabilities: CompactPlayerCapabilities) {
        composeRule.setContent {
            OmnisonicTheme {
                StyleEditorCompactCard(
                    state = StyleEditorCompactState(
                        activeId = "style",
                        capabilities = capabilities,
                    ),
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun rotationChoice(label: String): String = appContext().getString(
        R.string.style_editor_compact_choice_a11y,
        appContext().getString(R.string.style_editor_compact_thumbnail_rotation),
        label,
    )

    @Test
    fun unsupportedControlsAreDisabledAndExplained() {
        setCard(CompactPlayerCapabilities())

        listOf(
            R.string.style_editor_compact_floating,
            R.string.style_editor_compact_floating_protection,
            R.string.style_editor_compact_floating_shadow,
            R.string.style_editor_compact_thumbnail_prefer_animated,
            R.string.style_editor_compact_adaptive_color,
            R.string.style_editor_compact_progress_buffer,
            R.string.style_editor_compact_swipe_to_skip,
        ).forEach { label ->
            composeRule.onNodeWithContentDescription(appContext().getString(label))
                .assertIsNotEnabled()
        }
        listOf(
            R.string.style_editor_compact_floating_unavailable,
            R.string.style_editor_compact_thumbnail_animated_unavailable,
            R.string.style_editor_compact_adaptive_unavailable,
            R.string.style_editor_compact_progress_buffer_unavailable,
            R.string.style_editor_compact_swipe_unavailable,
        ).forEach { explanation ->
            composeRule.onNodeWithText(appContext().getString(explanation)).assertExists()
        }

        composeRule.onNodeWithText(appContext().getString(R.string.style_editor_compact_floating_title))
            .assertExists()
    }

    @Test
    fun supportedRotationStaysEnabled() {
        setCard(CompactPlayerCapabilities())

        composeRule.onNodeWithContentDescription(rotationChoice("Off")).assertIsEnabled()
        composeRule.onNodeWithContentDescription(rotationChoice("Fast")).assertIsEnabled()
    }

    @Test
    fun unsupportedRotationIsDisabledAndExplained() {
        setCard(CompactPlayerCapabilities(thumbnailRotation = false))

        composeRule.onNodeWithContentDescription(rotationChoice("Off")).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(rotationChoice("Fast")).assertIsNotEnabled()
        composeRule.onNodeWithText(
            appContext().getString(R.string.style_editor_compact_thumbnail_rotation_unavailable),
        ).assertExists()
    }
}
