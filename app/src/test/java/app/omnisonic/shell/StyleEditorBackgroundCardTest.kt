package app.omnisonic.shell

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import app.omnisonic.core.model.style.QualityTier
import app.omnisonic.core.model.style.StyleDecodeResult
import app.omnisonic.core.model.style.StyleDecoder
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.feature.settings.R
import app.omnisonic.feature.settings.styleeditor.StyleEditorBackgroundCard
import app.omnisonic.feature.settings.styleeditor.StyleEditorBackgroundPreset
import app.omnisonic.feature.settings.styleeditor.StyleEditorBackgroundState
import app.omnisonic.feature.settings.styleeditor.StyleEditorResetBaseChoice
import app.omnisonic.feature.settings.styleeditor.backgroundPresetFor
import app.omnisonic.style.AlbumArtBackdropLayer
import app.omnisonic.style.BackdropBlend
import app.omnisonic.style.BackdropBlurScope
import app.omnisonic.style.BackdropLayerType
import app.omnisonic.style.BackdropStack
import app.omnisonic.style.BlurBackdropLayer
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.SolidBackdropLayer
import app.omnisonic.style.StyleTokenResolver
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * T8E2-001/002 (card): the active background is identified even when it is not
 * one of the six presets, dropped layers are reported for the *active* stack,
 * and a missing derivation base offers an explicit choice instead of a silent
 * reset.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StyleEditorBackgroundCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun document(id: String): StyleDocument {
        val text = File("../style/src/main/assets/styles/$id.json").readText()
        val decoded = StyleDecoder.decode(text)
        assertThat(decoded).isInstanceOf(StyleDecodeResult.Decoded::class.java)
        return (decoded as StyleDecodeResult.Decoded).document
    }

    private fun artworkState(): StyleEditorBackgroundState {
        val document = document("builtin-player-artwork")
        val tokens = StyleTokenResolver.resolve(document)
        return StyleEditorBackgroundState(
            activeId = document.id,
            background = document.nowPlaying.background,
            selectedPreset = backgroundPresetFor(document.nowPlaying.background),
            resolvedStack = tokens.effects.backdropStack,
            effectsQuality = document.app.effects.quality,
            canResetBackground = false,
        )
    }

    private fun setCard(
        state: StyleEditorBackgroundState,
        onResetBackgroundTo: (String) -> Unit = {},
    ) {
        composeRule.setContent {
            OmnisonicTheme {
                StyleEditorBackgroundCard(
                    state = state,
                    onSelectPreset = {},
                    onSetLegibilityShield = {},
                    onResetBackground = {},
                    onResetBackgroundTo = onResetBackgroundTo,
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    @Config(sdk = [29])
    fun artworkPlayerAtApi29IsLabelledCustomAndReportsDroppedBlur() {
        val state = artworkState()
        // The Artwork Player's full-screen art/48 dp blur/gradient stack is not a
        // preset, so preset equality alone used to leave the card blank.
        assertThat(state.selectedPreset).isNull()
        setCard(state)

        composeRule.onNodeWithText("Custom background (not one of the presets)").assertExists()
        composeRule.onNodeWithText(
            "Some effects in this background are not available on this device or at this effects quality, so those layers are skipped.",
        ).assertExists()
        assertThat(state.activeDegradedTypes(apiLevel = 29)).isNotEmpty()
    }

    @Test
    @Config(sdk = [34])
    fun artworkPlayerAtApi34KeepsTheCustomLabelWithoutTheDroppedLayersNote() {
        val state = artworkState()
        setCard(state)

        composeRule.onNodeWithText("Custom background (not one of the presets)").assertExists()
        composeRule.onAllNodesWithText(
            "Some effects in this background are not available on this device or at this effects quality, so those layers are skipped.",
        ).assertCountEquals(0)
        assertThat(state.activeDegradedTypes(apiLevel = 34)).isEmpty()
    }

    @Test
    @Config(sdk = [34])
    fun aPresetBackgroundIsNotLabelledCustom() {
        val document = document("builtin-default")
        val background = StyleEditorBackgroundPreset.SOLID.document()
        val state = StyleEditorBackgroundState(
            activeId = document.id,
            background = background,
            selectedPreset = backgroundPresetFor(background),
            resolvedStack = StyleEditorBackgroundPreset.SOLID.stack(),
        )
        setCard(state)

        composeRule.onAllNodesWithText("Custom background (not one of the presets)").assertCountEquals(0)
    }

    @Test
    @Config(sdk = [34])
    fun aMissingBaseOffersAnExplicitChoiceInsteadOfTheResetButton() {
        val choices = listOf(
            StyleEditorResetBaseChoice(id = "builtin-player-artwork", name = "Artwork Player"),
        )
        setCard(
            StyleEditorBackgroundState(
                activeId = "mid",
                baseChoiceRequired = true,
                resetBaseChoices = choices,
                canResetBackground = false,
            ),
        )

        composeRule.onNodeWithText(
            "This style has no recorded base. Choose which style to restore the background from.",
        ).assertExists()
        composeRule.onNodeWithContentDescription("Restore background from Artwork Player")
            .assertExists()
        composeRule.onAllNodesWithText("Reset background", substring = false).assertCountEquals(0)
    }

    @Test
    @Config(sdk = [34])
    fun aRecordedButUnreadableBaseExplainsWhyAndOffersAChoice() {
        val choices = listOf(
            StyleEditorResetBaseChoice(id = "builtin-player-artwork", name = "Artwork Player"),
        )
        setCard(
            StyleEditorBackgroundState(
                activeId = "mid",
                recordedBaseId = "missing-base",
                recordedBaseUnreadable = true,
                resetBaseChoices = choices,
                canResetBackground = false,
            ),
        )

        composeRule.onNodeWithText(
            "The style this background resets to could not be read, so there is no reset target. Choose which style to restore the background from.",
        ).assertExists()
        composeRule.onNodeWithContentDescription("Restore background from Artwork Player")
            .assertExists()
        composeRule.onAllNodesWithText("Reset background", substring = false).assertCountEquals(0)
    }

    private fun importedState(stack: BackdropStack) = StyleEditorBackgroundState(
        activeId = "imported-style",
        background = document("builtin-default").nowPlaying.background,
        selectedPreset = null,
        resolvedStack = stack,
        effectsQuality = QualityTier.HIGH,
    )

    private val degradedNote =
        "Some effects in this background are not available on this device or at this effects quality, so those layers are skipped."

    @Test
    @Config(sdk = [34])
    fun anImportedNavBarScopedBlurIsReportedOnTheCard() {
        val stack = BackdropStack(
            layers = listOf(
                AlbumArtBackdropLayer(),
                BlurBackdropLayer(scope = BackdropBlurScope.NAV_BAR),
            ),
        )
        val state = importedState(stack)
        setCard(state)

        assertThat(state.activeDegradedTypes(apiLevel = 34)).contains(BackdropLayerType.BLUR)
        composeRule.onNodeWithText(degradedNote).assertExists()
    }

    @Test
    @Config(sdk = [34])
    fun anImportedNonNormalBlurBlendIsReportedOnTheCard() {
        val stack = BackdropStack(
            layers = listOf(
                AlbumArtBackdropLayer(),
                BlurBackdropLayer(
                    blend = BackdropBlend.SCREEN,
                    scope = BackdropBlurScope.NOW_PLAYING,
                ),
            ),
        )
        val state = importedState(stack)
        setCard(state)

        assertThat(state.activeDegradedTypes(apiLevel = 34)).contains(BackdropLayerType.BLUR)
        composeRule.onNodeWithText(degradedNote).assertExists()
    }

    @Test
    @Config(sdk = [34])
    fun anImportedLeadingBlurIsReportedOnTheCard() {
        // A blur with nothing before it has no paint path, so it is reported.
        val stack = BackdropStack(layers = listOf(BlurBackdropLayer(), SolidBackdropLayer()))
        val state = importedState(stack)
        setCard(state)

        assertThat(state.activeDegradedTypes(apiLevel = 34)).contains(BackdropLayerType.BLUR)
        composeRule.onNodeWithText(degradedNote).assertExists()
    }

    @Test
    @Config(sdk = [34])
    fun anImportedStackPastTheRetainedBlurBoundIsReportedOnTheCard() {
        val stack = BackdropStack(
            layers = listOf(SolidBackdropLayer()) + List(6) { BlurBackdropLayer() },
        )
        val state = importedState(stack)
        setCard(state)

        assertThat(state.activeDegradedTypes(apiLevel = 34)).contains(BackdropLayerType.BLUR)
        composeRule.onNodeWithText(degradedNote).assertExists()
    }
}
