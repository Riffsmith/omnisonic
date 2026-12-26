package app.omnisonic.shell

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.OnBackPressedDispatcher
import androidx.test.core.app.ApplicationProvider
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import app.omnisonic.feature.library.miniplayer.MiniPlayerUiState
import app.omnisonic.feature.library.nowplaying.NowPlayingEntry
import app.omnisonic.feature.library.nowplaying.NowPlayingViewModel
import app.omnisonic.feature.settings.R
import app.omnisonic.feature.settings.shell.MainTab
import app.omnisonic.feature.settings.shell.OnboardingGate
import app.omnisonic.feature.settings.shell.ShellPreferencesStore
import app.omnisonic.feature.settings.shell.ShellSettingsViewModel
import app.omnisonic.feature.settings.styleeditor.StyleEditorBackgroundPreset
import app.omnisonic.feature.settings.styleeditor.StyleEditorFontRole
import app.omnisonic.feature.settings.styleeditor.StyleEditorHubScreen
import app.omnisonic.feature.settings.styleeditor.StyleEditorHubState
import app.omnisonic.feature.settings.styleeditor.StyleEditorPlayerSurface
import app.omnisonic.feature.settings.styleeditor.StyleEditorViewModel
import app.omnisonic.core.data.style.FileStyleDerivationStore
import app.omnisonic.core.data.style.StyleExportResult
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.data.style.StyleRepository
import app.omnisonic.core.model.style.HeaderThumbnailStyle
import app.omnisonic.core.model.style.HomeSection
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NavTab
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.OrientationPair
import app.omnisonic.core.model.style.PlayerAction
import app.omnisonic.core.model.style.RowInfoField
import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleControlButton
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleExpandedPlayer
import app.omnisonic.core.model.style.StyleNavigation
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleSystemBarProtection
import app.omnisonic.core.model.style.StyleTabEntry
import app.omnisonic.core.model.style.StyleWriteResult
import app.omnisonic.core.model.style.StyleWriter
import app.omnisonic.style.ObservableStyleTokenSource
import app.omnisonic.style.ProfileStyleTokenSource
import app.omnisonic.style.LibraryList
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.StyleFontFamily
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun fixedShellState(
    startRoute: String = ShellRoutes.HOME,
    hasProvider: Boolean = true,
    styleOfferVisible: Boolean = false,
): ShellUiState = ShellUiState(
    tabs = MainTab.DEFAULT,
    startRoute = startRoute,
    onboardingComplete = startRoute == OnboardingGate.HOME_ROUTE,
    hasProvider = hasProvider,
    styleOfferVisible = styleOfferVisible,
)

/** Bottom-bar items carry Role.Tab; the settings screen's rows do not. */
private fun tabItem(label: String): SemanticsMatcher = SemanticsMatcher("tab '$label'") { node ->
    node.config.getOrNull(SemanticsProperties.Role) == Role.Tab &&
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true
}

private fun isAreaRow(): SemanticsMatcher = SemanticsMatcher("editor area row") { node ->
    node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("Open ") } == true
}

private fun areaRow(label: String): SemanticsMatcher = SemanticsMatcher("area row '$label'") { node ->
    node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "Open $label" } == true
}

/** The Styles screen's single active-style preview card (D-116 Q9). */
private fun previewCard(): SemanticsMatcher = SemanticsMatcher("style preview card") { node ->
    node.config.getOrNull(SemanticsProperties.ContentDescription)
        ?.any { it.startsWith("Style preview: ") } == true
}

private fun duplicateAction(): SemanticsMatcher = SemanticsMatcher("duplicate action") { node ->
    node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
        node.config.getOrNull(SemanticsProperties.ContentDescription)
            ?.any { it.startsWith("Duplicate ") } == true
}

private fun renameAction(): SemanticsMatcher = SemanticsMatcher("rename action") { node ->
    node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
        node.config.getOrNull(SemanticsProperties.ContentDescription)
            ?.any { it.startsWith("Rename ") } == true
}

private fun deleteAction(): SemanticsMatcher = SemanticsMatcher("delete action") { node ->
    node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
        node.config.getOrNull(SemanticsProperties.ContentDescription)
            ?.any { it.startsWith("Delete ") } == true
}

private fun hasText(): SemanticsMatcher = SemanticsMatcher("has text") { node ->
    node.config.contains(SemanticsProperties.Text)
}

/** The rename dialog's one text field, whichever name it currently holds. */
private fun editableField(): SemanticsMatcher = SemanticsMatcher("editable field") { node ->
    node.config.contains(SemanticsProperties.EditableText)
}

/** The `{area}` argument of the current destination, for pattern-route assertions. */
private fun currentArea(nav: NavHostController): String? =
    nav.currentBackStackEntry?.arguments?.getString(ShellRoutes.ARG_AREA)

/** A closed option that is both described by [description] and currently selected. */
private fun selectedChoice(description: String): SemanticsMatcher =
    SemanticsMatcher("selected '$description'") { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } ==
            true && node.config.getOrNull(SemanticsProperties.Selected) == true
    }

private const val CornerSliderLastValue = 3f

private fun cornerScaleSlider(description: String, value: Float): SemanticsMatcher =
    SemanticsMatcher("corner scale slider at $value") { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true &&
            node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) ==
            ProgressBarRangeInfo(value, 0f..3f, 2)
    }

/** All text in the semantics tree, in composition order, for card-order checks. */
private fun ComposeContentTestRule.orderedTexts(): List<String> {
    val out = mutableListOf<String>()
    fun walk(node: androidx.compose.ui.semantics.SemanticsNode) {
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
        node.children.forEach(::walk)
    }
    walk(onRoot().fetchSemanticsNode())
    return out
}

/**
 * TODO 5a on a real graph: the Settings row opens the hub, the hub lists the
 * eight areas in order as labelled buttons, the active name and preview follow
 * the store, back returns to Settings unchanged, the Home/Library previews use
 * the dedicated non-destructive routes, and the Now Playing preview opens the
 * hosted sheet over the editor route (D-100/D-109/D-114).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StyleEditorRouteTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun appContext() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private lateinit var sheet: PlayerSheetState
    private lateinit var backDispatcher: OnBackPressedDispatcher

    private fun setContent(
        editor: Pair<StyleEditorViewModel, app.omnisonic.core.data.style.StyleProfileStore> =
            testStyleEditorViewModel("route"),
        nowPlayingViewModel: NowPlayingViewModel = testNowPlayingViewModel(),
        tokenSource: ObservableStyleTokenSource? = null,
        miniPlayerState: MiniPlayerUiState = MiniPlayerUiState(),
        themeProbe: (@Composable () -> Unit)? = null,
        state: ShellUiState = fixedShellState(),
    ): NavHostController {
        lateinit var nav: NavHostController
        val settingsViewModel = ShellSettingsViewModel(
            ShellPreferencesStore.createAt(File("/tmp/opencode", "editor-${System.nanoTime()}.preferences_pb")),
        )
        val stepViewModel = testLibrarySyncStepViewModel()
        composeRule.setContent {
            val shellContent: @Composable () -> Unit = {
                val rememberedSheet = rememberPlayerSheetState()
                sheet = rememberedSheet
                backDispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current)
                    .onBackPressedDispatcher
                OmnisonicShell(
                    state = state,
                    settingsViewModel = settingsViewModel,
                    historySettingsViewModel = testHistorySettingsViewModel(),
                    providerSetupViewModel = testProviderSetupViewModel(),
                    browseViewModel = testBrowseViewModel(),
                    syncStepViewModelProvider = { stepViewModel },
                    syncManagerViewModel = testLibrarySyncManagerViewModel(),
                    pendingSyncViewModel = testPendingSyncViewModel(),
                    searchViewModel = testSearchViewModel(),
                    navController = rememberNavController().also { nav = it },
                    sheetState = rememberedSheet,
                    miniPlayerState = miniPlayerState,
                    detailViewModelProvider = { testDetailViewModel() },
                    nowPlayingViewModelProvider = { nowPlayingViewModel },
                    queueViewModelProvider = { testQueueViewModel() },
                    historyViewModelProvider = { testHistoryViewModel() },
                    downloadsViewModelProvider = { testDownloadsViewModel() },
                    styleEditorViewModelProvider = { editor.first },
                )
                themeProbe?.invoke()
            }
            if (tokenSource == null) {
                OmnisonicTheme(content = shellContent)
            } else {
                OmnisonicTheme(source = tokenSource, content = shellContent)
            }
        }
        composeRule.waitForIdle()
        return nav
    }

    private fun openEditor() {
        composeRule.onNode(tabItem("Settings")).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Style editor").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun settingsRowAppearsOnceAndNavigatesToTheEditorHub() {
        val nav = setContent()

        composeRule.onNode(tabItem("Settings")).performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Style editor").assertCountEquals(1)

        composeRule.onNodeWithText("Style editor").performClick()
        composeRule.waitForIdle()

        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR)
        composeRule.onNode(areaRow("Styles")).assertExists()
    }

    @Test
    fun hubListsEveryAreaRowInOrderAsLabelledButtons() {
        val nav = setContent()
        openEditor()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR)

        val rows = composeRule.onAllNodes(isAreaRow()).fetchSemanticsNodes()
            .map { node -> node.config.getOrNull(SemanticsProperties.ContentDescription)!!.first() }

        assertThat(rows).containsExactly(
            "Open Styles",
            "Open Appearance",
            "Open Home",
            "Open Library",
            "Open Navigation",
            "Open Now playing",
            "Open Import/export",
            "Open Advanced",
        ).inOrder()
    }

    @Test
    fun appearanceAreaShowsTheRecordedCardsWithOnlyTheScopedControls() {
        val editor = testStyleEditorViewModel("appearance")
        val nav = setContent(editor)
        openEditor()

        composeRule.onNode(areaRow("Appearance")).performScrollTo().performClick()
        composeRule.waitForIdle()

        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_AREA)
        assertThat(currentArea(nav)).isEqualTo("appearance")

        val colour = appContext().getString(R.string.style_editor_appearance_colour)
        val shape = appContext().getString(R.string.style_editor_appearance_shape)
        val text = appContext().getString(R.string.style_editor_appearance_text)
        val effects = appContext().getString(R.string.style_editor_appearance_effects)
        val cardTitles = setOf(colour, shape, text, effects)
        assertThat(composeRule.orderedTexts().filter { it in cardTitles })
            .containsExactly(colour, shape, text, effects)
            .inOrder()

        listOf(
            R.string.style_editor_appearance_color_source,
            R.string.style_editor_appearance_seed,
            R.string.style_editor_appearance_palette,
            R.string.style_editor_appearance_contrast,
            R.string.style_editor_appearance_corner_scale,
            R.string.style_editor_appearance_font_title,
            R.string.style_editor_appearance_font_body,
            R.string.style_editor_appearance_font_nav,
            R.string.style_editor_appearance_quality,
        ).forEach { label ->
            composeRule.onNodeWithText(appContext().getString(label)).assertExists()
        }
        listOf(
            R.string.style_editor_appearance_font_system,
            R.string.style_editor_appearance_font_sans,
            R.string.style_editor_appearance_font_serif,
            R.string.style_editor_appearance_font_monospace,
        ).forEach { option ->
            composeRule.onNodeWithContentDescription(
                appContext().getString(
                    R.string.style_editor_appearance_choice_a11y,
                    appContext().getString(R.string.style_editor_appearance_font_title),
                    appContext().getString(option),
                ),
            ).assertExists()
        }

        listOf("Backdrop", "Lyrics", "Undo", "Reset all").forEach { forbidden ->
            composeRule.onAllNodesWithText(forbidden).assertCountEquals(0)
        }
        composeRule.onAllNodesWithText(appContext().getString(R.string.style_editor_appearance_reset))
            .assertCountEquals(0)
    }

    @Test
    fun appearanceAreaWritesOneRoleLiveAndOffersOnlyThatFieldsReset() {
        val editor = testStyleEditorViewModel("appearance-write")
        setContent(editor)
        openEditor()
        composeRule.onNode(areaRow("Appearance")).performScrollTo().performClick()
        composeRule.waitForIdle()

        val titleLabel = appContext().getString(R.string.style_editor_appearance_font_title)
        val serif = appContext().getString(R.string.style_editor_appearance_font_serif)
        val serifChoice = appContext().getString(
            R.string.style_editor_appearance_choice_a11y,
            titleLabel,
            serif,
        )
        composeRule.onNodeWithContentDescription(serifChoice)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        val state = runBlocking {
            withTimeout(5_000) {
                editor.first.appearanceState.first {
                    it.pendingField == null && it.fontFamilies.title == "serif"
                }
            }
        }
        assertThat(state.activeId).isNotNull()
        assertThat(state.activeId).isNotEqualTo("builtin-default")
        assertThat(state.fontFamilies.body).isNull()
        assertThat(state.fontFamilies.nav).isNull()
        assertThat(state.failure).isNull()

        composeRule.onNode(selectedChoice(serifChoice)).assertExists()
        composeRule.onAllNodesWithText(appContext().getString(R.string.style_editor_appearance_reset))
            .assertCountEquals(1)
    }

    @Test
    fun appearancePreviewShowsTheRealTypeRolesAndBackdrop() {
        setContent()
        openEditor()
        composeRule.onNode(areaRow("Appearance")).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Live preview").assertExists()
        listOf("Title preview", "Body preview", "Navigation preview").forEach { label ->
            composeRule.onNodeWithText(label).assertExists()
        }
        composeRule.onNodeWithText("2 backdrop layers render at this quality.").assertExists()
    }

    @Test
    fun cornerScaleSliderSnapsToEveryExistingValueAndCommitsTheSelection() {
        val editor = testStyleEditorGraph("corner-slider")
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Appearance")).performScrollTo().performClick()
        composeRule.waitForIdle()

        val slider = appContext().getString(R.string.style_editor_appearance_corner_scale)
        composeRule.onNodeWithContentDescription(slider).performScrollTo()
        composeRule.onNode(cornerScaleSlider(slider, 0f)).assertExists()

        val selections = listOf(
            1f to app.omnisonic.core.model.style.CornerRoundness.MEDIUM,
            2f to app.omnisonic.core.model.style.CornerRoundness.LARGE,
            3f to app.omnisonic.core.model.style.CornerRoundness.EXTRA_LARGE,
            0f to app.omnisonic.core.model.style.CornerRoundness.DEFAULT,
        )
        composeRule.onNodeWithContentDescription(slider).fetchSemanticsNode().config
            .getOrNull(SemanticsActions.SetProgress)
            .let { assertThat(it).isNotNull() }
        selections.forEach { (value, expected) ->
            composeRule.onNodeWithContentDescription(slider).performTouchInput {
                // Stay inside the track: the thumb-inset edges miss the gesture area.
                val x = (width * (value / CornerSliderLastValue))
                    .coerceIn(width * 0.05f, width * 0.95f)
                click(Offset(x, height / 2f))
            }
            composeRule.runOnIdle {
                val state = editor.viewModel.appearanceState.value
                println("SLIDER DEBUG expected=$expected actual=${state.cornerScale} pending=${state.pendingField} id=${state.activeId} failure=${state.failure}")
            }
            composeRule.waitForEditorState {
                val state = editor.viewModel.appearanceState.value
                state.cornerScale == expected && state.pendingField == null
            }
            composeRule.onNode(cornerScaleSlider(slider, value)).assertExists()
        }
    }

    @Test
    fun fontRoleEditsReachTheLiveMaterialTypographyWithoutOverwritingOtherRoles() {
        val editor = testStyleEditorGraph("font-theme")
        var titleFamily = StyleFontFamily.SYSTEM_DEFAULT.family
        var bodyFamily = StyleFontFamily.SYSTEM_DEFAULT.family
        var navigationFamily = StyleFontFamily.SYSTEM_DEFAULT.family
        setContent(
            editor = editor.viewModel to editor.store,
            tokenSource = editor.tokenSource,
            themeProbe = {
                titleFamily = MaterialTheme.typography.titleLarge.fontFamily
                bodyFamily = MaterialTheme.typography.bodyMedium.fontFamily
                navigationFamily = MaterialTheme.typography.labelMedium.fontFamily
            },
        )
        openEditor()
        composeRule.onNode(areaRow("Appearance")).performScrollTo().performClick()
        composeRule.waitForIdle()

        val roles = listOf(
            Triple(
                R.string.style_editor_appearance_font_title,
                R.string.style_editor_appearance_font_serif,
                StyleEditorFontRole.TITLE,
            ),
            Triple(
                R.string.style_editor_appearance_font_body,
                R.string.style_editor_appearance_font_monospace,
                StyleEditorFontRole.BODY,
            ),
            Triple(
                R.string.style_editor_appearance_font_nav,
                R.string.style_editor_appearance_font_sans,
                StyleEditorFontRole.NAV,
            ),
        )
        roles.forEach { (roleLabel, optionLabel, role) ->
            val description = appContext().getString(
                R.string.style_editor_appearance_choice_a11y,
                appContext().getString(roleLabel),
                appContext().getString(optionLabel),
            )
            composeRule.onNodeWithContentDescription(description).performScrollTo().performClick()
            composeRule.waitForEditorState {
                when (role) {
                    StyleEditorFontRole.TITLE -> titleFamily == StyleFontFamily.SERIF.family
                    StyleEditorFontRole.BODY -> bodyFamily == StyleFontFamily.MONOSPACE.family
                    StyleEditorFontRole.NAV -> navigationFamily == StyleFontFamily.SANS_SERIF.family
                }
            }
        }

        assertThat(titleFamily).isEqualTo(StyleFontFamily.SERIF.family)
        assertThat(bodyFamily).isEqualTo(StyleFontFamily.MONOSPACE.family)
        assertThat(navigationFamily).isEqualTo(StyleFontFamily.SANS_SERIF.family)
    }

    @Test
    fun hubShowsTheActiveStyleNameAndLivePreviewFromTheStore() {
        val editor = testStyleEditorViewModel("hub")
        setContent(editor)
        openEditor()

        composeRule.onNodeWithContentDescription("Style preview: Default Style").assertExists()

        composeRule.runOnIdle { runBlocking { editor.second.switch("builtin-compact-list") } }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Style preview: Compact List").assertExists()
    }

    @Test
    fun backFromTheHubReturnsToSettingsWithoutAStyleChange() {
        val editor = testStyleEditorViewModel("back")
        val nav = setContent(editor)
        openEditor()

        composeRule.runOnIdle { nav.popBackStack() }
        composeRule.waitForIdle()

        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.SETTINGS)
        val activeId = runBlocking { withTimeout(5_000) { editor.second.activeId.first() } }
        assertThat(activeId).isNull()
    }

    @Test
    fun areaRowsOpenSubScreensAndTheBackChainReturnsToTheHub() {
        val nav = setContent()
        openEditor()

        composeRule.onNode(areaRow("Home")).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_AREA)
        assertThat(currentArea(nav)).isEqualTo("home")
        composeRule.onNodeWithText("View on Home").assertExists()

        composeRule.runOnIdle { nav.popBackStack() }
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR)

        composeRule.runOnIdle { nav.popBackStack() }
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.SETTINGS)
    }

    @Test
    fun homePreviewUsesTheNonDestructiveRouteAndKeepsTheEditorSession() {
        val editor = testStyleEditorViewModel("homepreview")
        val nav = setContent(editor)
        composeRule.runOnIdle { runBlocking { editor.second.switch("builtin-compact-list") } }
        composeRule.waitForIdle()
        openEditor()

        composeRule.onNode(areaRow("Home")).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("View on Home").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_PREVIEW)
        assertThat(currentArea(nav)).isEqualTo("home")
        assertThat(nav.currentBackStack.value.map { it.destination.route }.filterNotNull()).containsExactly(
            ShellRoutes.HOME,
            ShellRoutes.SETTINGS,
            ShellRoutes.STYLE_EDITOR,
            ShellRoutes.STYLE_EDITOR_AREA,
            ShellRoutes.STYLE_EDITOR_PREVIEW,
        ).inOrder()

        composeRule.runOnIdle { nav.popBackStack() }
        composeRule.waitForIdle()
        composeRule.runOnIdle { nav.popBackStack() }
        composeRule.waitForIdle()

        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR)
        composeRule.onNodeWithContentDescription("Style preview: Compact List").assertExists()
    }

    @Test
    fun libraryPreviewUsesTheNonDestructiveRouteAndKeepsTheEditorBackStack() {
        val nav = setContent()
        openEditor()

        composeRule.onNode(areaRow("Library")).performScrollTo().performClick()
        composeRule.waitForIdle()
        // TODO 7c gives the Library area its column steppers above the preview
        // action, so the button is below the fold on a phone-sized screen.
        composeRule.onNodeWithText("View on Library").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_PREVIEW)
        assertThat(currentArea(nav)).isEqualTo("library")
        assertThat(nav.previousBackStackEntry?.destination?.route)
            .isEqualTo(ShellRoutes.STYLE_EDITOR_AREA)
        assertThat(nav.currentBackStack.value.map { it.destination.route }).contains(ShellRoutes.STYLE_EDITOR)

        composeRule.runOnIdle { nav.popBackStack() }
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_AREA)
        assertThat(currentArea(nav)).isEqualTo("library")
    }

    @Test
    fun nowPlayingAreaShowsTheBackgroundCardWithOnlyPresetAndLegibilityControls() {
        setContent()
        openEditor()

        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(appContext().getString(R.string.style_editor_background_title))
            .assertExists()
        StyleEditorBackgroundPreset.entries.forEach { preset ->
            composeRule.onNodeWithContentDescription(
                appContext().getString(
                    R.string.style_editor_background_choice_a11y,
                    appContext().getString(preset.labelRes),
                ),
            ).assertExists()
        }
        composeRule.onNodeWithContentDescription(
            appContext().getString(R.string.style_editor_background_legibility),
        ).assertExists()
        // The default background is its own base, so no reset is offered yet.
        composeRule.onAllNodesWithText(
            appContext().getString(R.string.style_editor_background_reset),
        ).assertCountEquals(0)
        // No preview subsystem and no second quality control on this card.
        listOf("Colour", "Color", "Lyrics").forEach { forbidden ->
            composeRule.onAllNodesWithText(forbidden).assertCountEquals(0)
        }
    }

    @Test
    fun nowPlayingAreaShowsTheLayoutEditorWithEachBlockRowOnce() {
        setContent()
        openEditor()
        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(
            appContext().getString(R.string.style_editor_now_playing_title),
        ).assertExists()
        composeRule.onNodeWithText(
            appContext().getString(R.string.style_editor_now_playing_surface_compact),
        ).assertExists()
        listOf("Artwork", "Controls", "Progress").forEach { block ->
            composeRule.onAllNodesWithText(block).assertCountEquals(1)
        }
        // Nothing is hidden in the default layout, so the hidden section is absent.
        composeRule.onAllNodesWithText(
            appContext().getString(R.string.style_editor_now_playing_hidden_title),
        ).assertCountEquals(0)
        // Every operation is a button; hiding CONTROLS is never offered, and a
        // visible essential block has no visibility button at all (T8R-F5).
        composeRule.onNodeWithContentDescription("Hide Artwork").assertExists()
        composeRule.onNodeWithContentDescription("Hide Controls").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Show Controls").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Move Artwork up").assertExists()
        // T8A-03: compact has no secondary row, so it offers no QUEUE/LYRICS.
        composeRule.onNodeWithContentDescription("Add Queue").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Add Lyrics").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Insert %title% into Title").assertExists()
        // T8A-02: no compact fixed top-bar slots are offered.
        composeRule.onAllNodesWithText(
            appContext().getString(R.string.style_editor_now_playing_slot_top_bar_title),
        ).assertCountEquals(0)
        composeRule.onAllNodesWithText(
            appContext().getString(R.string.style_editor_now_playing_slot_top_bar_subtitle),
        ).assertCountEquals(0)
        // The background card and the one preview action are still on this area.
        composeRule.onNodeWithText(appContext().getString(R.string.style_editor_background_title))
            .assertExists()
        composeRule.onNodeWithText("View in Now playing").assertExists()
    }

    @Test
    fun compactPlayerCardOffersEveryTierAControlOnlyOnTheCompactSurface() {
        setContent()
        openEditor()
        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(appContext().getString(R.string.style_editor_compact_title))
            .assertExists()
        listOf(
            appContext().getString(R.string.style_editor_compact_choice_a11y, "Size", "Small"),
            appContext().getString(R.string.style_editor_compact_choice_a11y, "Size", "Large"),
            appContext().getString(R.string.style_editor_compact_choice_a11y, "Thumbnail shape", "Circle"),
            appContext().getString(R.string.style_editor_compact_choice_a11y, "Thumbnail rotation", "Fast"),
            appContext().getString(R.string.style_editor_compact_choice_a11y, "Control button colour", "Primary"),
            appContext().getString(R.string.style_editor_compact_choice_a11y, "Progress colour", "No override"),
            appContext().getString(R.string.style_editor_compact_left_handed),
        ).forEach { description ->
            composeRule.onNodeWithContentDescription(description).assertExists()
        }
        composeRule.onNodeWithContentDescription(
            appContext().getString(R.string.style_editor_compact_increase_a11y, "Back seek amount"),
        ).assertExists()
        composeRule.onNodeWithContentDescription(
            appContext().getString(R.string.style_editor_compact_color_hex_a11y, "Control button colour"),
        ).assertExists()

        composeRule.onNodeWithText(
            appContext().getString(R.string.style_editor_now_playing_surface_portrait),
        ).performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(appContext().getString(R.string.style_editor_compact_title))
            .assertCountEquals(0)
    }

    @Test
    fun compactPlayerCardShowsUnsupportedControlsDisabledWithExplanations() {
        setContent()
        openEditor()
        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()

        listOf(
            R.string.style_editor_compact_colors_title to "Colours and effects",
            R.string.style_editor_compact_seek_title to "Gestures and seeking",
            R.string.style_editor_compact_floating_title to "Floating mode",
        ).forEach { (id, expected) ->
            assertThat(appContext().getString(id)).isEqualTo(expected)
            composeRule.onNodeWithText(expected).assertExists()
        }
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
        composeRule.onNodeWithContentDescription(
            appContext().getString(
                R.string.style_editor_compact_choice_a11y,
                appContext().getString(R.string.style_editor_compact_thumbnail_rotation),
                "Fast",
            ),
        ).assertIsEnabled()
    }

    @Test
    fun nowPlayingLayoutEditorReordersInsideTheSessionAndPreviewKeepsIt() {
        val editor = testStyleEditorGraph("layoutreorder")
        // A real queue entry makes the compact bar actually paint after the
        // hosted sheet closes, so the moved order is asserted on geometry.
        val nowPlayingViewModel = NowPlayingViewModel(NoopPlaybackController(testQueueState(2, 0)))
        val nav = setContent(
            editor.viewModel to editor.store,
            nowPlayingViewModel,
            tokenSource = editor.tokenSource,
            miniPlayerState = MiniPlayerUiState(
                entry = NowPlayingEntry(
                    queueItemId = 1,
                    title = "Track 1",
                    artistName = "The Late Shift",
                    cover = null,
                ),
                isPlaying = true,
            ),
        )
        openEditor()
        composeRule.runOnUiThread { sheet.viewportPx = 1_000f }
        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()

        val playbackBefore = nowPlayingViewModel.state.value
        composeRule.onNodeWithContentDescription("Move Title up")
            .performScrollTo()
            .performClick()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.blocks.firstOrNull()?.kind ==
                app.omnisonic.core.model.style.NowPlayingBlockKind.TITLE
        }
        composeRule.waitForIdle()

        assertThat(editor.viewModel.hubState.value.undoAvailable).isTrue()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_AREA)
        assertThat(currentArea(nav)).isEqualTo("nowPlaying")

        composeRule.onNodeWithText("View in Now playing").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertThat(sheet.isVisible).isTrue()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_AREA)
        assertThat(currentArea(nav)).isEqualTo("nowPlaying")
        assertThat(nowPlayingViewModel.state.value).isEqualTo(playbackBefore)
        assertThat(editor.viewModel.hubState.value.undoAvailable).isTrue()

        composeRule.runOnUiThread { backDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        assertThat(sheet.isVisible).isFalse()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_AREA)
        assertThat(editor.viewModel.hubState.value.undoAvailable).isTrue()

        // The stored document and the painted compact bar both follow the real
        // profile token flow (T8F2-C01).
        val activeId = checkNotNull(editor.viewModel.nowPlayingState.value.activeId)
        val stored = (editor.repository.read(activeId) as StyleReadResult.Loaded).document
        assertThat(stored.nowPlaying.compact.blocks.map { it.kind }.take(2))
            .containsExactly(NowPlayingBlockKind.TITLE, NowPlayingBlockKind.ARTWORK)
            .inOrder()
        val title = composeRule.onNodeWithText("Track 1", useUnmergedTree = true)
            .getBoundsInRoot()
        val artwork = composeRule.onNodeWithTag("mini-player-artwork", useUnmergedTree = true)
            .getBoundsInRoot()
        assertThat(title.right).isAtMost(artwork.left)
    }

    @Test
    fun nowPlayingPreviewOpensTheHostedSheetOverTheEditorRouteAndBackReturns() {
        val editor = testStyleEditorViewModel("nowplaying")
        val nowPlayingViewModel = testNowPlayingViewModel()
        val nav = setContent(editor, nowPlayingViewModel)
        openEditor()
        composeRule.runOnUiThread { sheet.viewportPx = 1_000f }

        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_AREA)
        assertThat(currentArea(nav)).isEqualTo("nowPlaying")

        val playbackBefore = nowPlayingViewModel.state.value
        val undoBefore = editor.first.hubState.value.undoAvailable

        composeRule.onNodeWithText("View in Now playing").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertThat(sheet.isVisible).isTrue()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_AREA)
        assertThat(currentArea(nav)).isEqualTo("nowPlaying")
        assertThat(nowPlayingViewModel.state.value).isEqualTo(playbackBefore)
        assertThat(editor.first.hubState.value.undoAvailable).isEqualTo(undoBefore)

        composeRule.runOnUiThread { backDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        assertThat(sheet.isVisible).isFalse()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_AREA)
        assertThat(currentArea(nav)).isEqualTo("nowPlaying")
    }

    @Test
    fun undoAffordanceIsHiddenOnTheRealGraphWhileTheSessionHasNoEntry() {
        setContent()
        openEditor()

        val appliedUndo = appContext().getString(R.string.style_editor_applied_undo)
        composeRule.onAllNodesWithText(appliedUndo).assertCountEquals(0)
    }

    @Test
    fun undoAffordanceIsHiddenWithoutAnEntryOnThePureHubScreen() {
        composeRule.setContent {
            OmnisonicTheme {
                Column {
                    StyleEditorHubScreen(
                        state = StyleEditorHubState(activeStyleName = "Default Style", undoAvailable = false),
                        onOpenArea = {},
                        onUndo = {},
                        onBack = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(appContext().getString(R.string.style_editor_applied_undo))
            .assertCountEquals(0)
    }

    @Test
    fun undoAffordanceShowsAndDispatchesOnlyWhenAnEntryExists() {
        var undoClicks = 0
        composeRule.setContent {
            OmnisonicTheme {
                Column {
                    StyleEditorHubScreen(
                        state = StyleEditorHubState(activeStyleName = "Default Style", undoAvailable = true),
                        onOpenArea = {},
                        onUndo = { undoClicks++ },
                        onBack = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(appContext().getString(R.string.style_editor_applied_undo))
            .performClick()
        composeRule.waitForIdle()
        assertThat(undoClicks).isEqualTo(1)
    }

    @Test
    fun undoAffordanceAppearsOnTheHubAfterARealEditSurvivesSubScreenMovementAndUndoes() {
        val editor = testStyleEditorViewModel("undo-live")
        val nav = setContent(editor)
        openEditor()

        composeRule.onNode(areaRow("Appearance")).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(
            appContext().getString(R.string.style_editor_appearance_corner_scale),
        ).performScrollTo().performTouchInput {
            click(Offset(width * (2f / CornerSliderLastValue), height / 2f))
        }
        composeRule.waitForIdle()
        runBlocking { withTimeout(5_000) { editor.first.hubState.first { it.undoAvailable } } }

        // Moving inside the outer editor route keeps the session.
        composeRule.runOnIdle { nav.popBackStack() }
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR)

        val appliedUndo = appContext().getString(R.string.style_editor_applied_undo)
        composeRule.onNodeWithText(appliedUndo).assertExists()

        composeRule.onNodeWithText(appliedUndo).performClick()
        composeRule.waitForIdle()
        runBlocking { withTimeout(5_000) { editor.first.hubState.first { !it.undoAvailable } } }
        composeRule.onAllNodesWithText(appliedUndo).assertCountEquals(0)
    }

    @Test
    fun stylesAreaListsEveryStyleMarksOnlyTheActiveOneAndShowsOnePreviewCard() {
        val editor = testStyleEditorGraph("styles")
        val nav = setContent(editor.viewModel to editor.store)
        openEditor()

        composeRule.onNode(areaRow("Styles")).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_AREA)
        assertThat(currentArea(nav)).isEqualTo("styles")

        composeRule.onAllNodes(previewCard()).assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Style preview: Default Style").assertExists()
        composeRule.onAllNodesWithText("Active").assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Apply Default Style, currently active").assertExists()
        composeRule.onNodeWithContentDescription("Apply Compact List").assertExists()

        composeRule.onNodeWithContentDescription("Apply Compact List").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Apply Compact List, currently active").assertExists()
        composeRule.onNodeWithContentDescription("Apply Default Style").assertExists()
        composeRule.onAllNodesWithText("Active").assertCountEquals(1)
        composeRule.onAllNodes(previewCard()).assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Style preview: Compact List").assertExists()
    }

    @Test
    fun stylesPreviewCardFollowsTheActiveStyleAppliedElsewhere() {
        val editor = testStyleEditorGraph("stylesfollow")
        setContent(editor.viewModel to editor.store)
        openEditor()

        composeRule.onNode(areaRow("Styles")).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { runBlocking { editor.store.switch("builtin-large-cover") } }
        composeRule.waitForIdle()

        composeRule.onAllNodes(previewCard()).assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Style preview: Large Cover").assertExists()
        composeRule.onNodeWithContentDescription("Apply Large Cover, currently active").assertExists()
        composeRule.onAllNodesWithText("Active").assertCountEquals(1)
    }

    @Test
    fun stylesAreaOffersDuplicateOnEveryRowAndRenameOnlyOnUserStyles() {
        val editor = testStyleEditorGraph("lifecycle")
        editor.repository.write(StyleDocument(id = "mine", name = "Mine"))
        setContent(editor.viewModel to editor.store)
        openEditor()

        composeRule.onNode(areaRow("Styles")).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodes(duplicateAction()).assertCountEquals(8)
        composeRule.onAllNodes(renameAction()).assertCountEquals(1)
        composeRule.onAllNodes(deleteAction()).assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Delete Mine").assertExists()
        composeRule.onNodeWithContentDescription("Rename Mine").assertExists()
        composeRule.onNodeWithContentDescription("Duplicate Default Style").assertExists()
        composeRule.onAllNodes(previewCard()).assertCountEquals(1)
        composeRule.onAllNodesWithText("Active").assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Apply Default Style, currently active")
            .assertExists()

        val texts = composeRule.onAllNodes(hasText()).fetchSemanticsNodes()
            .flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text }
        assertThat(texts.any { it.contains("Damaged", ignoreCase = true) }).isFalse()
        assertThat(texts.any { it.contains("Undo", ignoreCase = true) }).isFalse()
    }

    @Test
    fun deletingAUserStyleFromTheStylesScreenAsksFirstAndThenRemovesIt() {
        val editor = testStyleEditorGraph("deleteui")
        editor.repository.write(StyleDocument(id = "mine", name = "Mine"))
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Styles")).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Delete Mine")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Delete Mine?").assertExists()
        composeRule.onNodeWithText(
            "This permanently deletes the style file. It cannot be recovered from the app.",
        ).assertExists()
        assertThat(runBlocking { editor.repository.list().map { it.id } }).contains("mine")

        composeRule.onNodeWithText("Delete style").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Apply Mine").assertDoesNotExist()
        composeRule.onAllNodes(deleteAction()).assertCountEquals(0)
        composeRule.onAllNodes(previewCard()).assertCountEquals(1)
        composeRule.onAllNodesWithText("Active").assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Style preview: Default Style").assertExists()
        assertThat(runBlocking { editor.repository.list().map { it.id } }).doesNotContain("mine")
    }

    @Test
    fun damagedStyleIsSurfacedWithOnlyTheSafeRecoveryActions() {
        val editor = testStyleEditorGraph("damagedui")
        editor.stylesDir.mkdirs()
        File(editor.stylesDir, "broken${StyleRepository.FILE_SUFFIX}")
            .writeText("{ not a style\n")
        // One ordinary write re-lists, so the route observes the damaged file.
        editor.repository.write(StyleDocument(id = "mine", name = "Mine"))
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Styles")).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Needs attention").assertExists()
        composeRule.onNodeWithContentDescription("Style needing attention: broken").assertExists()
        composeRule.onNodeWithContentDescription("Apply broken").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Export the raw file for broken").assertExists()
        composeRule.onNodeWithContentDescription("Reset broken to the default style").assertExists()
        composeRule.onNodeWithContentDescription("Delete broken").assertExists()
        composeRule.onAllNodes(previewCard()).assertCountEquals(1)
        composeRule.onAllNodesWithText("Active").assertCountEquals(1)

        composeRule.onNodeWithContentDescription("Export the raw file for broken")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Raw file ready", substring = true).assertExists()
        composeRule.onNodeWithText("Dismiss").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Raw file ready", substring = true).assertDoesNotExist()
    }

    @Test
    fun duplicatingABuiltInFromTheStylesScreenAddsACopyWithoutSwitching() {
        val editor = testStyleEditorGraph("duplicateui")
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Styles")).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Duplicate Default Style").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Apply Default Style copy").assertExists()
        composeRule.onNodeWithContentDescription("Apply Default Style, currently active")
            .assertExists()
        composeRule.onAllNodesWithText("Active").assertCountEquals(1)
        composeRule.onAllNodes(previewCard()).assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Style preview: Default Style").assertExists()
    }

    @Test
    fun renamingAUserStyleFromTheDialogUpdatesTheRowAndKeepsItActive() {
        val editor = testStyleEditorGraph("renameui")
        editor.repository.write(StyleDocument(id = "mine", name = "Mine"))
        runBlocking { editor.store.switch("mine") }
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Styles")).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Rename Mine")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNode(editableField()).assertTextContains("Mine")
        composeRule.onNode(editableField()).performTextReplacement("Mine renamed")
        composeRule.onNodeWithText("Rename style").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Apply Mine renamed, currently active")
            .assertExists()
        composeRule.onAllNodesWithText("Active").assertCountEquals(1)
        composeRule.onAllNodes(previewCard()).assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Style preview: Mine renamed").assertExists()
        composeRule.onNodeWithContentDescription("Rename Mine renamed").assertExists()
    }

    @Test
    fun duplicatingWhenDerivationCannotBeRecordedShowsThePartialCopyMessage() {
        // The copy file commits; the derivation entry cannot be written.
        val editor = testStyleEditorGraph("duplicate-partial") { file ->
            FileStyleDerivationStore(file, replace = { _, _ -> false })
        }
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Styles")).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Duplicate Default Style")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        val partial = appContext().getString(R.string.style_editor_styles_duplicate_failure_partial)
        val kept = appContext().getString(R.string.style_editor_styles_duplicate_failure_kept)
        composeRule.onNodeWithText(partial).assertExists()
        composeRule.onAllNodesWithText(kept).assertCountEquals(0)
        composeRule.onNodeWithText("Could not duplicate Default Style.", substring = true)
            .assertExists()
        // The copy really is in the list and the active style did not move.
        composeRule.onNodeWithContentDescription("Apply Default Style copy").assertExists()
        composeRule.onNodeWithContentDescription("Apply Default Style, currently active")
            .assertExists()
        assertThat(runBlocking { editor.repository.list().map { it.name } })
            .contains("Default Style copy")
    }

    @Test
    fun nowPlayingSectionResetThroughTheRenderedButtonRestoresOnlyThatSection() {
        val editor = testStyleEditorGraph("nowplaying-reset")
        val nav = setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()

        val resetDescription =
            appContext().getString(R.string.style_editor_now_playing_reset_screen_a11y)
        val resetLabel = appContext().getString(R.string.style_editor_now_playing_reset_screen)
        // The stored layout already equals its base, so the control is not offered.
        composeRule.onAllNodesWithContentDescription(resetDescription).assertCountEquals(0)

        // One real reorder; the first edit of a built-in auto-copies it and stays
        // inside the same session.
        composeRule.onNodeWithContentDescription("Move Title up").performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.blocks.firstOrNull()?.kind ==
                NowPlayingBlockKind.TITLE
        }
        composeRule.waitForIdle()
        val activeId = editor.viewModel.appearanceState.value.activeId!!
        val beforeReset = (editor.repository.read(activeId) as StyleReadResult.Loaded).document

        // The visible label and the accessible control are the same affordance.
        composeRule.onNodeWithText(resetLabel).performScrollTo().assertExists()
        composeRule.onNodeWithContentDescription(resetDescription).assertExists()
        composeRule.onNodeWithContentDescription(resetDescription)
            .performScrollTo()
            .performClick()
        composeRule.waitForEditorState { !editor.viewModel.nowPlayingState.value.canResetScreen }
        composeRule.waitForIdle()

        val afterReset = (editor.repository.read(activeId) as StyleReadResult.Loaded).document
        assertThat(afterReset.nowPlaying).isNotEqualTo(beforeReset.nowPlaying)
        // The sibling APP section keeps every value it had.
        assertThat(afterReset.app).isEqualTo(beforeReset.app)
        composeRule.onAllNodesWithContentDescription(resetDescription).assertCountEquals(0)

        // Exactly one reset was recorded: a single Undo returns the moved layout,
        // not the base layout and not the post-reset layout.
        composeRule.runOnIdle { nav.popBackStack() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(appContext().getString(R.string.style_editor_applied_undo))
            .assertExists()
            .performClick()
        composeRule.waitForEditorState { editor.viewModel.nowPlayingState.value.canResetScreen }
        val afterUndo = (editor.repository.read(activeId) as StyleReadResult.Loaded).document
        assertThat(afterUndo.nowPlaying).isEqualTo(beforeReset.nowPlaying)
        assertThat(afterUndo.app).isEqualTo(beforeReset.app)
        // The reorder's own entry is still on the stack.
        assertThat(editor.viewModel.hubState.value.undoAvailable).isTrue()
    }

    private fun compactStyle(
        id: String,
        name: String,
        buttons: List<StyleControlButton> = listOf(
            StyleControlButton(PlayerAction.PLAY_PAUSE),
            StyleControlButton(PlayerAction.NEXT),
        ),
    ): StyleDocument = StyleDocument(
        id = id,
        name = name,
        nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(
                blocks = listOf(
                    NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                    NowPlayingBlock(NowPlayingBlockKind.TITLE),
                    NowPlayingBlock(NowPlayingBlockKind.SUBTITLE),
                    NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                    NowPlayingBlock(NowPlayingBlockKind.PROGRESS),
                ),
                buttons = buttons,
            ),
        ),
    )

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
    fun nowPlayingHideAndShowThroughRenderedButtonsReverseOneBlock() {
        val editor = testStyleEditorGraph("nowplaying-hideshow")
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Hide Artwork").performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.hiddenBlocks.any {
                it.kind == NowPlayingBlockKind.ARTWORK
            }
        }
        composeRule.waitForIdle()

        val hiddenTitle = appContext().getString(R.string.style_editor_now_playing_hidden_title)
        composeRule.onNodeWithText(hiddenTitle).assertExists()
        composeRule.onNodeWithContentDescription("Show Artwork").assertExists()
        composeRule.onNodeWithContentDescription("Hide Artwork").assertDoesNotExist()
        val copyId = checkNotNull(editor.viewModel.nowPlayingState.value.activeId)
        val hidden = (editor.repository.read(copyId) as StyleReadResult.Loaded).document
        assertThat(hidden.nowPlaying.compact.blocks.first {
            it.kind == NowPlayingBlockKind.ARTWORK
        }.visible).isFalse()
        assertThat(editor.viewModel.hubState.value.undoAvailable).isTrue()

        composeRule.onNodeWithContentDescription("Show Artwork").performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.blocks.any {
                it.kind == NowPlayingBlockKind.ARTWORK
            }
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText(hiddenTitle).assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Hide Artwork").assertExists()
        val shown = (editor.repository.read(copyId) as StyleReadResult.Loaded).document
        assertThat(shown.nowPlaying.compact.blocks.first {
            it.kind == NowPlayingBlockKind.ARTWORK
        }.visible).isTrue()
    }

    @Test
    fun nowPlayingAddThroughRenderedButtonInsertsOneOfferedKind() {
        val editor = testStyleEditorGraph("nowplaying-add")
        val styleId = "add-style"
        editor.repository.write(
            StyleDocument(
                id = styleId,
                name = "Add Style",
                nowPlaying = StyleNowPlaying(
                    expanded = OrientationPair(
                        portrait = StyleExpandedPlayer(
                            blocks = listOf(
                                NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                                NowPlayingBlock(NowPlayingBlockKind.TITLE),
                                NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                            ),
                        ),
                        landscape = StyleExpandedPlayer(),
                    ),
                ),
            ),
        )
        runBlocking { editor.store.switch(styleId) }
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForEditorState {
            composeRule.onAllNodesWithText(
                appContext().getString(R.string.style_editor_now_playing_surface_compact),
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(
            appContext().getString(R.string.style_editor_now_playing_surface_portrait),
        ).performClick()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.surface ==
                app.omnisonic.feature.settings.styleeditor.StyleEditorPlayerSurface.EXPANDED_PORTRAIT
        }
        composeRule.waitForIdle()

        val kind = checkNotNull(
            editor.viewModel.nowPlayingState.value.insertableKinds.firstOrNull(),
        )
        composeRule.onNodeWithContentDescription("Add ${blockLabel(kind)}")
            .performScrollTo()
            .performClick()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.blocks.any { it.kind == kind }
        }
        composeRule.waitForIdle()

        val copyId = checkNotNull(editor.viewModel.nowPlayingState.value.activeId)
        val stored = (editor.repository.read(copyId) as StyleReadResult.Loaded).document
        assertThat(stored.nowPlaying.expanded.portrait.blocks.map { it.kind }).contains(kind)
        assertThat(editor.viewModel.hubState.value.undoAvailable).isTrue()
    }

    @Test
    fun nowPlayingButtonResetOffersOnlyProspectivelyValidSlots() {
        val editor = testStyleEditorGraph("nowplaying-button-reset")
        editor.repository.write(
            compactStyle(
                id = "reset-base",
                name = "Reset Base",
                buttons = listOf(
                    StyleControlButton(PlayerAction.PLAY_PAUSE),
                    StyleControlButton(PlayerAction.NEXT),
                ),
            ),
        )
        editor.repository.write(
            compactStyle(
                id = "reset-current",
                name = "Reset Current",
                buttons = listOf(
                    StyleControlButton(PlayerAction.PREVIOUS),
                    StyleControlButton(PlayerAction.PLAY_PAUSE),
                ),
            ),
        )
        editor.derivations.set("reset-current", "reset-base")
        runBlocking { editor.store.switch("reset-current") }
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()

        // Both prospective resets would either duplicate PLAY_PAUSE or remove
        // the only one, so no Reset button is offered for these slots (T8R-F1).
        composeRule.onNodeWithContentDescription("Reset Previous").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Reset Play/pause").assertDoesNotExist()
        composeRule.onAllNodesWithText(
            appContext().getString(R.string.style_editor_now_playing_reset),
        ).assertCountEquals(0)
    }

    @Test
    fun nowPlayingLyricsHostOffersNeitherHideNorReset() {
        val editor = testStyleEditorGraph("nowplaying-lyrics-host")
        val base = StyleDocument(
            id = "lyrics-base",
            name = "Lyrics Base",
            nowPlaying = StyleNowPlaying(
                expanded = OrientationPair(
                    portrait = StyleExpandedPlayer(
                        blocks = listOf(
                            NowPlayingBlock(NowPlayingBlockKind.ARTWORK, visible = false),
                            NowPlayingBlock(NowPlayingBlockKind.LYRICS),
                            NowPlayingBlock(NowPlayingBlockKind.TITLE),
                            NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                        ),
                    ),
                    landscape = StyleExpandedPlayer(),
                ),
            ),
        )
        val current = StyleDocument(
            id = "lyrics-current",
            name = "Lyrics Current",
            nowPlaying = StyleNowPlaying(
                expanded = OrientationPair(
                    portrait = StyleExpandedPlayer(
                        blocks = listOf(
                            NowPlayingBlock(NowPlayingBlockKind.ARTWORK),
                            NowPlayingBlock(NowPlayingBlockKind.LYRICS),
                            NowPlayingBlock(NowPlayingBlockKind.TITLE),
                            NowPlayingBlock(NowPlayingBlockKind.CONTROLS),
                        ),
                        buttons = listOf(
                            StyleControlButton(PlayerAction.PLAY_PAUSE),
                            StyleControlButton(PlayerAction.OPEN_LYRICS),
                        ),
                    ),
                    landscape = StyleExpandedPlayer(),
                ),
            ),
        )
        editor.repository.write(base)
        editor.repository.write(current)
        editor.derivations.set("lyrics-current", "lyrics-base")
        runBlocking { editor.store.switch("lyrics-current") }
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.activeId == "lyrics-current"
        }
        composeRule.waitForEditorState {
            composeRule.onAllNodesWithText(
                appContext().getString(R.string.style_editor_now_playing_surface_compact),
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(
            appContext().getString(R.string.style_editor_now_playing_surface_portrait),
        ).performClick()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.blocks.any {
                it.kind == NowPlayingBlockKind.LYRICS
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Hide Artwork").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Hide Lyrics").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Reset Artwork").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Reset Lyrics").assertDoesNotExist()
    }

    @Test
    fun nowPlayingMoveBoundariesAreDisabledThroughRenderedButtons() {
        setContent()
        openEditor()
        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Move Artwork up")
            .performScrollTo()
            .assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Move Progress down")
            .performScrollTo()
            .assertIsNotEnabled()
    }

    @Test
    fun nowPlayingFailureIsShownThroughTheRealRoute() {
        val editor = testStyleEditorGraph("nowplaying-failure", replace = { _, _ -> false })
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Move Title up").performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.failure != null
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Could not change the layout.", substring = true)
            .assertExists()
    }

    @Test
    fun nowPlayingPendingDisablesEveryOtherOperation() {
        val latch = CountDownLatch(1)
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "editor-io")
        }
        try {
            val editor = testStyleEditorGraph(
                "nowplaying-pending",
                replace = { temp, target ->
                    latch.await(5, TimeUnit.SECONDS)
                    temp.renameTo(target)
                },
                ioDispatcher = executor.asCoroutineDispatcher(),
            )
            setContent(editor.viewModel to editor.store)
            openEditor()
            composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithContentDescription("Move Title up").performScrollTo().performClick()
            composeRule.waitForEditorState { editor.viewModel.nowPlayingState.value.pending }
            composeRule.waitForIdle()

            composeRule.onNodeWithContentDescription("Hide Artwork").assertIsNotEnabled()
            composeRule.onNodeWithContentDescription("Move Artwork down")
                .performScrollTo()
                .assertIsNotEnabled()

            latch.countDown()
            composeRule.waitForEditorState { !editor.viewModel.nowPlayingState.value.pending }
            composeRule.waitForIdle()
            composeRule.onNodeWithContentDescription("Hide Artwork")
                .performScrollTo()
                .assertIsEnabled()
                .assertHasClickAction()
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun nowPlayingExpandedTemplateSlotsAreAllReachable() {
        val editor = testStyleEditorGraph("nowplaying-template-slots")
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(
            appContext().getString(R.string.style_editor_now_playing_surface_portrait),
        ).performClick()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.textSlots.size == 4
        }
        composeRule.waitForIdle()

        val context = appContext()
        listOf(
            R.string.style_editor_now_playing_slot_title,
            R.string.style_editor_now_playing_slot_subtitle,
            R.string.style_editor_now_playing_slot_top_bar_title,
            R.string.style_editor_now_playing_slot_top_bar_subtitle,
        ).forEach { slot ->
            assertThat(
                composeRule.onAllNodesWithText(context.getString(slot)).fetchSemanticsNodes(),
            ).isNotEmpty()
        }
        val topBarTitle = context.getString(R.string.style_editor_now_playing_slot_top_bar_title)
        composeRule.onNodeWithContentDescription("Insert %artist% into $topBarTitle")
            .performScrollTo()
            .performClick()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.textSlots.first {
                it.slot.name == "TOP_BAR_TITLE"
            }.template.contains("%artist%")
        }
        composeRule.waitForIdle()

        val copyId = checkNotNull(editor.viewModel.nowPlayingState.value.activeId)
        val stored = (editor.repository.read(copyId) as StyleReadResult.Loaded).document
        assertThat(stored.nowPlaying.expanded.portrait.topBar.text.title.template)
            .contains("%artist%")
        assertThat(editor.viewModel.hubState.value.undoAvailable).isTrue()
    }

    @Test
    fun homeAreaOffersButtonReorderAndHideOnceAndThePreviewKeepsTheSession() {
        val editor = testStyleEditorViewModel("home-rows")
        val nav = setContent(editor)
        openEditor()
        composeRule.onNode(areaRow("Home")).performScrollTo().performClick()
        composeRule.waitForIdle()

        val context = appContext()
        composeRule.onNodeWithText(context.getString(R.string.style_editor_home_title))
            .assertExists()
        val rows = listOf(
            R.string.style_editor_home_section_recently_played,
            R.string.style_editor_home_section_recently_added,
            R.string.style_editor_home_section_most_played,
            R.string.style_editor_home_section_favorites,
        ).map { context.getString(it) }
        // Each stored row appears once; nothing is hidden in the default style.
        rows.forEach { label -> composeRule.onAllNodesWithText(label).assertCountEquals(1) }
        composeRule.onAllNodesWithText(context.getString(R.string.style_editor_home_hidden_title))
            .assertCountEquals(0)

        // Reorder is a labelled button, reachable without a gesture.
        composeRule.onNodeWithContentDescription("Move ${rows[3]} up").performClick()
        composeRule.waitForEditorState {
            editor.first.homeState.value.rows.map { it.section } == listOf(
                HomeSection.RECENTLY_PLAYED,
                HomeSection.RECENTLY_ADDED,
                HomeSection.FAVORITES,
                HomeSection.MOST_PLAYED,
            )
        }
        composeRule.waitForIdle()

        // Hiding moves the row to the Hidden rows section, and Show is its twin.
        composeRule.onNodeWithContentDescription("Hide ${rows[3]}").performClick()
        composeRule.waitForEditorState {
            editor.first.homeState.value.hiddenRows.any { it.section == HomeSection.FAVORITES }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.style_editor_home_hidden_title))
            .assertExists()
        composeRule.onNodeWithContentDescription("Show ${rows[3]}").assertExists()
        // Each row still appears exactly once across both sections.
        rows.forEach { label -> composeRule.onAllNodesWithText(label).assertCountEquals(1) }

        // The preview keeps the non-destructive route and returns to these rows.
        composeRule.onNodeWithText(context.getString(R.string.style_editor_preview_home))
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_PREVIEW)

        composeRule.runOnIdle { nav.popBackStack() }
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_AREA)
        assertThat(currentArea(nav)).isEqualTo("home")
        composeRule.onNodeWithContentDescription("Show ${rows[3]}").assertExists()
    }

    @Test
    fun libraryAreaStepsColumnsForEveryRenderedListAndNeverSongs() {
        val editor = testStyleEditorViewModel("library-columns")
        setContent(editor)
        openEditor()
        composeRule.onNode(areaRow("Library")).performScrollTo().performClick()
        composeRule.waitForIdle()

        val context = appContext()
        composeRule.onNodeWithText(context.getString(R.string.style_editor_library_title))
            .assertExists()
        listOf(
            R.string.style_editor_library_list_albums,
            R.string.style_editor_library_list_artists,
            R.string.style_editor_library_list_genres,
            R.string.style_editor_library_list_playlists,
        ).forEach { label ->
            composeRule.onAllNodesWithText(context.getString(label)).assertCountEquals(1)
        }
        // D-102/F-20: the Songs list renders rows, so it gets no column stepper.
        composeRule.onAllNodesWithText(context.getString(R.string.style_editor_library_list_songs))
            .assertCountEquals(0)

        val playlistsBefore = editor.first.libraryState.value.rows
            .first { it.list == LibraryList.PLAYLISTS }
        val albums = context.getString(R.string.style_editor_library_list_albums)
        val portrait = context.getString(R.string.style_editor_library_portrait)
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.style_editor_library_increase_a11y, albums, portrait),
        ).performClick()
        composeRule.waitForEditorState {
            editor.first.libraryState.value.rows
                .first { it.list == LibraryList.ALBUMS }
                .portraitColumns == 4
        }
        composeRule.waitForIdle()

        val state = editor.first.libraryState.value
        assertThat(state.failure).isNull()
        assertThat(state.rows.first { it.list == LibraryList.PLAYLISTS })
            .isEqualTo(playlistsBefore)
        assertThat(state.rows.first { it.list == LibraryList.ALBUMS }.landscapeColumns)
            .isEqualTo(5)
    }

    @Test
    fun libraryAreaOffersSpacingHeaderChromeRowInfoAndCollapsedControls() {
        val editor = testStyleEditorViewModel("library-presentation")
        setContent(editor)
        openEditor()
        composeRule.onNode(areaRow("Library")).performScrollTo().performClick()
        composeRule.waitForIdle()
        val context = appContext()

        listOf(
            R.string.style_editor_library_spacing_title,
            R.string.style_editor_library_header_title,
            R.string.style_editor_library_chrome_title,
            R.string.style_editor_library_row_info_title,
            R.string.style_editor_library_collapsed_title,
        ).forEach { title ->
            composeRule.onNodeWithText(context.getString(title))
                .performScrollTo()
                .assertExists()
        }
        val spacingSurfaces = listOf(
            R.string.style_editor_library_list_albums,
            R.string.style_editor_library_list_artists,
            R.string.style_editor_library_list_genres,
            R.string.style_editor_library_list_playlists,
            R.string.style_editor_library_list_album_tracks,
            R.string.style_editor_library_list_artist_albums,
            R.string.style_editor_library_list_artist_songs,
            R.string.style_editor_library_list_genre_songs,
            R.string.style_editor_library_list_playlist_tracks,
        )
        spacingSurfaces.forEach { listRes ->
            val label = context.getString(listRes)
            composeRule.onNodeWithText(
                context.getString(R.string.style_editor_library_spacing_row_label, label),
            ).performScrollTo().assertExists()
        }
        composeRule.onAllNodesWithText(
            context.getString(
                R.string.style_editor_library_spacing_row_label,
                context.getString(R.string.style_editor_library_list_songs),
            ),
        ).assertCountEquals(0)
        listOf(
            R.string.style_editor_library_header_album,
            R.string.style_editor_library_header_artist,
            R.string.style_editor_library_header_genre,
            R.string.style_editor_library_header_playlist,
        ).forEach { headerRes ->
            val header = context.getString(headerRes)
            listOf(
                R.string.style_editor_library_header_square,
                R.string.style_editor_library_header_rounded,
                R.string.style_editor_library_header_circle,
                R.string.style_editor_library_header_hidden,
            ).forEach { styleRes ->
                composeRule.onNodeWithContentDescription(
                    context.getString(
                        R.string.style_editor_library_choice_a11y,
                        header,
                        context.getString(styleRes),
                    ),
                ).performScrollTo().assertExists()
            }
        }

        val albumTracks = context.getString(R.string.style_editor_library_list_album_tracks)
        val portrait = context.getString(R.string.style_editor_library_portrait)
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.style_editor_library_increase_spacing_a11y,
                albumTracks,
                portrait,
            ),
        ).performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.first.libraryState.value.spacingRows
                .first { it.list == LibraryList.ALBUM_TRACKS }
                .portraitSpacing == 9f
        }

        val albumHeader = context.getString(R.string.style_editor_library_header_album)
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.style_editor_library_choice_a11y,
                albumHeader,
                context.getString(R.string.style_editor_library_header_circle),
            ),
        ).performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.first.libraryState.value.headerThumbnails.album == HeaderThumbnailStyle.CIRCLE
        }

        val collapseAlbums = context.getString(R.string.style_editor_library_collapsed_artist_albums)
        composeRule.onNodeWithContentDescription(collapseAlbums)
            .performScrollTo()
            .performClick()
        composeRule.waitForEditorState {
            editor.first.libraryState.value.collapsed.artistAlbums
        }

        val itemCount = context.getString(R.string.style_editor_library_chrome_item_count)
        composeRule.onNodeWithContentDescription(itemCount)
            .performScrollTo()
            .performClick()
        composeRule.waitForEditorState {
            !editor.first.libraryState.value.showItemCount
        }

        val field1 = context.getString(R.string.style_editor_library_song_info_field_1)
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.style_editor_library_choice_a11y,
                field1,
                context.getString(R.string.style_editor_library_row_info_codec),
            ),
        ).performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.first.libraryState.value.songInfo == listOf(RowInfoField.CODEC)
        }
        val field2 = context.getString(R.string.style_editor_library_song_info_field_2)
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.style_editor_library_choice_a11y,
                field2,
                context.getString(R.string.style_editor_library_row_info_bitrate),
            ),
        ).performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.first.libraryState.value.songInfo ==
                listOf(RowInfoField.CODEC, RowInfoField.BITRATE)
        }

        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.style_editor_library_reset_spacing_a11y,
                albumTracks,
                portrait,
            ),
        ).performScrollTo().assertExists()
        composeRule.onNodeWithContentDescription(
            context.getString(
                R.string.style_editor_library_reset_header_a11y,
                albumHeader,
            ),
        ).performScrollTo().assertExists()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.style_editor_library_reset_chrome_a11y),
        ).performScrollTo().assertExists()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.style_editor_library_reset_song_info_a11y),
        ).performScrollTo().assertExists()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.style_editor_library_reset_collapsed_a11y, collapseAlbums),
        ).performScrollTo().assertExists()

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.style_editor_library_reset_song_info_a11y),
        ).performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.first.libraryState.value.songInfo.isEmpty()
        }

        composeRule.onNodeWithContentDescription(
            context.getString(R.string.style_editor_library_reset_screen_a11y),
        ).performScrollTo().performClick()
        composeRule.waitForEditorState {
            !editor.first.libraryState.value.canResetLibrary
        }
        val resetState = editor.first.libraryState.value
        assertThat(resetState.failure).isNull()
        assertThat(resetState.spacingRows.first { it.list == LibraryList.ALBUM_TRACKS }.portraitSpacing)
            .isEqualTo(8f)
        assertThat(resetState.headerThumbnails.album).isEqualTo(HeaderThumbnailStyle.ROUNDED)
        assertThat(resetState.collapsed.artistAlbums).isFalse()
        assertThat(resetState.showItemCount).isTrue()
    }

    @Test
    fun nowPlayingRemainingTimeSwitchIsOnlyOnExpandedSurfaces() {
        val editor = testStyleEditorGraph("remaining-time")
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Now playing")).performScrollTo().performClick()
        composeRule.waitForIdle()
        val context = appContext()
        val label = context.getString(R.string.style_editor_now_playing_remaining_time)

        composeRule.onAllNodesWithText(label).assertCountEquals(0)
        composeRule.onNodeWithText(
            context.getString(R.string.style_editor_now_playing_surface_portrait),
        ).performClick()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.surface ==
                StyleEditorPlayerSurface.EXPANDED_PORTRAIT
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(label).performScrollTo().assertExists()

        composeRule.onNodeWithContentDescription(label).performScrollTo().performClick()
        composeRule.waitForEditorState {
            !editor.viewModel.nowPlayingState.value.showRemainingTime
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.style_editor_now_playing_reset_remaining_time_a11y),
        ).performScrollTo().assertExists()

        composeRule.onNodeWithText(
            context.getString(R.string.style_editor_now_playing_surface_landscape),
        ).performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.surface ==
                StyleEditorPlayerSurface.EXPANDED_LANDSCAPE
        }
        composeRule.waitForIdle()
        assertThat(editor.viewModel.nowPlayingState.value.showRemainingTime).isTrue()
        composeRule.onNodeWithContentDescription(label).performScrollTo().assertExists()
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.style_editor_now_playing_reset_remaining_time_a11y),
        ).assertDoesNotExist()

        composeRule.onNodeWithText(
            context.getString(R.string.style_editor_now_playing_surface_compact),
        ).performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.viewModel.nowPlayingState.value.surface == StyleEditorPlayerSurface.COMPACT
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(label).assertCountEquals(0)
        composeRule.onNodeWithContentDescription(label).assertDoesNotExist()
    }

    @Test
    fun noEditorCopyPromisesStateTheAppDoesNotHave() {
        setContent()
        openEditor()

        composeRule.onNode(areaRow("Styles")).performScrollTo().performClick()
        composeRule.waitForIdle()

        val texts = composeRule.onAllNodes(hasText()).fetchSemanticsNodes()
            .flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text.lowercase() }
        listOf("unsaved", "previewing", "saves as you change").forEach { promise ->
            assertThat(texts.any { it.contains(promise) }).isFalse()
        }
    }

    @Test
    fun advancedAreaShowsTheExactExportBytesReadOnly() {
        val editor = testStyleEditorGraph("advanced")
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Advanced")).performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.viewModel.advancedState.value.document != null
        }
        composeRule.waitForIdle()

        val document = checkNotNull(editor.viewModel.advancedState.value.document)
        val export = runBlocking { editor.coordinator.exportNormalized(document.styleId) }
        assertThat(export).isInstanceOf(StyleExportResult.Exported::class.java)
        assertThat(document.text).isEqualTo((export as StyleExportResult.Exported).text)

        composeRule.onNodeWithText(document.text).assertExists()
        composeRule.onNodeWithText("Style id").assertExists()
        composeRule.onNodeWithText(document.styleId).assertExists()
        composeRule.onNodeWithText("Schema version").assertExists()
        composeRule.onNodeWithText(document.schemaVersion.toString()).assertExists()
        composeRule.onNodeWithContentDescription("Active style JSON document, read-only")
            .assertExists()
        composeRule.onNodeWithContentDescription("Copy the active style JSON").assertExists()
        composeRule.onAllNodes(editableField()).assertCountEquals(0)
    }

    @Test
    fun copyJsonFromAdvancedCopiesTheExactStoredBytes() {
        val editor = testStyleEditorGraph("advanced-copy")
        setContent(editor.viewModel to editor.store)
        openEditor()
        composeRule.onNode(areaRow("Advanced")).performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.viewModel.advancedState.value.document != null
        }
        composeRule.waitForIdle()
        val document = checkNotNull(editor.viewModel.advancedState.value.document)

        composeRule.onNodeWithContentDescription("Copy the active style JSON")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        val clipboard = appContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertThat(clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            .isEqualTo(document.text)
        composeRule.onNodeWithText("JSON copied.").assertExists()
    }

    @Test
    fun editorHeadingsAreStableAndEveryButtonIsLabelled() {
        val editor = testStyleEditorGraph("headings")
        setContent(editor.viewModel to editor.store)
        openEditor()

        assertThat(headingTexts()).containsExactly("Style editor")
        composeRule.onNodeWithContentDescription("Back").assertExists()
        composeRule.onAllNodes(isAreaRow()).assertCountEquals(8)

        composeRule.onNode(areaRow("Advanced")).performScrollTo().performClick()
        composeRule.waitForEditorState {
            editor.viewModel.advancedState.value.document != null
        }
        composeRule.waitForIdle()

        assertThat(headingTexts()).containsExactly("Advanced")
        composeRule.onNodeWithContentDescription("Back").assertExists()
        composeRule.onNodeWithContentDescription("Copy the active style JSON").assertExists()
    }

    @Test
    fun navigationAreaShowsTypeCardsRailExplanationAndBlocksHidingSettings() {
        val editor = testStyleEditorViewModel("navigation-area")
        val nav = setContent(editor)
        openEditor()
        composeRule.onNode(areaRow("Navigation")).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR_AREA)
        assertThat(currentArea(nav)).isEqualTo("navigation")

        val context = appContext()
        listOf(
            R.string.style_editor_navigation_tabs_title,
            R.string.style_editor_navigation_type_title,
            R.string.style_editor_navigation_inverted,
            R.string.style_editor_navigation_transparency,
            R.string.style_editor_navigation_floating_title,
            R.string.style_editor_navigation_status_title,
            R.string.style_editor_navigation_bar_title,
        ).forEach { label ->
            composeRule.onNodeWithText(context.getString(label)).assertExists()
        }
        composeRule.onNodeWithText(
            context.getString(R.string.style_editor_navigation_rail_landscape_only),
        ).assertExists()

        composeRule.onNodeWithContentDescription("Hide Settings")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(
            context.getString(R.string.style_editor_navigation_warning_title),
        ).assertExists()
        composeRule.onNodeWithText(
            context.getString(R.string.style_editor_navigation_warning_do_not_show),
        ).performClick()
        composeRule.onNodeWithText(
            context.getString(R.string.style_editor_navigation_warning_cancel),
        ).performClick()
        composeRule.waitForEditorState {
            editor.first.navigationState.value.hideSettingsWarningSuppressed
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Hide Settings")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(
            context.getString(R.string.style_editor_navigation_warning_body),
        ).assertExists()
        composeRule.onNodeWithText(
            context.getString(R.string.style_editor_navigation_warning_title),
        ).assertDoesNotExist()
        assertThat(
            editor.first.navigationState.value.navigation.tabs
                .first { it.tab == app.omnisonic.core.model.style.NavTab.SETTINGS }.visible,
        ).isTrue()
    }

    @Test
    fun hiddenSettingsGearPushesTheSettingsRouteAndBackReturnsHome() {
        val document = StyleDocument(
            id = "nav-gear",
            name = "Nav gear",
            navigation = StyleNavigation(
                tabs = listOf(
                    StyleTabEntry(NavTab.HOME),
                    StyleTabEntry(NavTab.LIBRARY),
                    StyleTabEntry(NavTab.SEARCH),
                    StyleTabEntry(NavTab.SETTINGS, visible = false),
                ),
                settingsShortcut = app.omnisonic.core.model.style.StyleSettingsShortcut(home = true),
            ),
        )
        val source = ProfileStyleTokenSource(flowOf(document))
        val state = ShellUiState(
            tabs = listOf(MainTab.HOME, MainTab.LIBRARY, MainTab.SEARCH),
            startRoute = ShellRoutes.HOME,
            onboardingComplete = true,
            hasProvider = true,
        )
        val nav = setContent(state = state, tokenSource = source)
        composeRule.waitForIdle()
        composeRule.onAllNodes(tabItem("Settings")).assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Open Settings").assertExists().performClick()
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.SETTINGS)
        composeRule.onNodeWithText("Style editor").assertExists()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.HOME)
    }

    @Test
    fun settingsGearIsAbsentWhenTheShortcutIsDisabled() {
        val source = ProfileStyleTokenSource(flowOf(StyleDocument(id = "nav", name = "Nav")))
        setContent(tokenSource = source)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithContentDescription("Open Settings").assertCountEquals(0)
    }

    @Test
    fun hiddenCurrentTabFallsBackToTheFirstVisibleTab() {
        val state = ShellUiState(
            tabs = listOf(MainTab.HOME, MainTab.LIBRARY),
            startRoute = ShellRoutes.SEARCH,
            onboardingComplete = true,
            hasProvider = true,
        )
        val nav = setContent(state = state)
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.HOME)
    }

    @Test
    fun invertedBottomBarMovesToTheTopEdge() {
        val source = ProfileStyleTokenSource(
            flowOf(
                StyleDocument(
                    id = "nav-inverted",
                    name = "Nav inverted",
                    navigation = StyleNavigation(inverted = true),
                ),
            ),
        )
        setContent(tokenSource = source)
        composeRule.waitForIdle()
        val rootBounds = composeRule.onRoot().getBoundsInRoot()
        val rootHeight = (rootBounds.bottom - rootBounds.top).value
        val tabTop = composeRule.onNode(tabItem("Home")).getBoundsInRoot().top.value
        assertThat(tabTop).isLessThan(rootHeight / 2f)
    }

    @Test
    fun systemBarProtectionUsesRealInsetHeightsAndNeverConsumesClicks() {
        val source = ProfileStyleTokenSource(
            flowOf(
                StyleDocument(
                    id = "nav-protection",
                    name = "Nav protection",
                    navigation = StyleNavigation(
                        statusBar = StyleSystemBarProtection(enabled = true, transparency = 0.25f),
                        navigationBar = StyleSystemBarProtection(enabled = true, transparency = 0.5f),
                    ),
                ),
            ),
        )
        composeRule.setContent {
            OmnisonicTheme(source = source) {
                SystemBarProtectionOverlay(statusHeight = 24.dp, navigationHeight = 48.dp)
            }
        }
        composeRule.waitForIdle()
        val status = composeRule.onNodeWithTag("systemBarProtectionStatus")
        val navigation = composeRule.onNodeWithTag("systemBarProtectionNavigation")
        status.assertExists().assertHasNoClickAction()
        navigation.assertExists().assertHasNoClickAction()
        val statusBounds = status.getBoundsInRoot()
        val navigationBounds = navigation.getBoundsInRoot()
        assertThat((statusBounds.bottom - statusBounds.top).value).isAtLeast(23.5f)
        assertThat((statusBounds.bottom - statusBounds.top).value).isAtMost(24.5f)
        assertThat((navigationBounds.bottom - navigationBounds.top).value).isAtLeast(47.5f)
        assertThat((navigationBounds.bottom - navigationBounds.top).value).isAtMost(48.5f)
    }

    @Test
    fun noRenderedEditorCopySaysTheme() {
        val nav = setContent()
        openEditor()

        assertThat(renderedCopy().any { it.lowercase().contains("theme") }).isFalse()

        composeRule.onNode(areaRow("Import/export")).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertThat(renderedCopy().any { it.lowercase().contains("theme") }).isFalse()

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR)
        composeRule.onNode(areaRow("Advanced")).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertThat(renderedCopy().any { it.lowercase().contains("theme") }).isFalse()
    }

    @Test
    fun theStyleOfferOpensTheHubAndBackReturnsHome() {
        val nav = setContent(state = fixedShellState(styleOfferVisible = true))

        composeRule.onNodeWithText("Open Style editor").assertExists()
        composeRule.onNodeWithText("Open Style editor").performClick()
        composeRule.waitForIdle()

        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.STYLE_EDITOR)

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()

        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.HOME)
    }

    @Test
    fun theStyleOfferIsDismissibleWithoutBlockingTheShell() {
        val nav = setContent(state = fixedShellState(styleOfferVisible = true))

        composeRule.onNodeWithText("Not now").performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("Open Style editor").assertCountEquals(0)

        composeRule.onNode(tabItem("Settings")).performClick()
        composeRule.waitForIdle()

        assertThat(nav.currentDestination?.route).isEqualTo(ShellRoutes.SETTINGS)
    }

    @Test
    fun theStyleOfferSurvivesSavedStateRestorationUntilTheUserActs() {
        var offerVisible by mutableStateOf(true)
        val restoration = StateRestorationTester(composeRule)
        val editor = testStyleEditorViewModel("restore")
        val settingsViewModel = ShellSettingsViewModel(
            ShellPreferencesStore.createAt(
                File("/tmp/opencode", "restore-${System.nanoTime()}.preferences_pb"),
            ),
        )
        val stepViewModel = testLibrarySyncStepViewModel()
        restoration.setContent {
            val shellContent: @Composable () -> Unit = {
                val rememberedSheet = rememberPlayerSheetState()
                backDispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current)
                    .onBackPressedDispatcher
                OmnisonicShell(
                    state = fixedShellState(styleOfferVisible = offerVisible),
                    settingsViewModel = settingsViewModel,
                    historySettingsViewModel = testHistorySettingsViewModel(),
                    providerSetupViewModel = testProviderSetupViewModel(),
                    browseViewModel = testBrowseViewModel(),
                    syncStepViewModelProvider = { stepViewModel },
                    syncManagerViewModel = testLibrarySyncManagerViewModel(),
                    pendingSyncViewModel = testPendingSyncViewModel(),
                    searchViewModel = testSearchViewModel(),
                    navController = rememberNavController(),
                    sheetState = rememberedSheet,
                    detailViewModelProvider = { testDetailViewModel() },
                    nowPlayingViewModelProvider = { testNowPlayingViewModel() },
                    queueViewModelProvider = { testQueueViewModel() },
                    historyViewModelProvider = { testHistoryViewModel() },
                    downloadsViewModelProvider = { testDownloadsViewModel() },
                    styleEditorViewModelProvider = { editor.first },
                    onStyleOfferShown = { offerVisible = false },
                )
            }
            OmnisonicTheme(content = shellContent)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Open Style editor").assertExists()

        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Open Style editor").assertExists()

        composeRule.onNodeWithText("Not now").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Open Style editor").assertCountEquals(0)

        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Open Style editor").assertCountEquals(0)
    }

    @Test
    fun theStyleOfferIsAbsentWhenTheShellStateDoesNotShowIt() {
        setContent(state = fixedShellState(styleOfferVisible = false))

        composeRule.onAllNodesWithText("Open Style editor").assertCountEquals(0)
    }

    private fun headingTexts(): List<String> {
        val out = mutableListOf<String>()
        fun walk(node: androidx.compose.ui.semantics.SemanticsNode) {
            if (node.config.contains(SemanticsProperties.Heading)) {
                node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            }
            node.children.forEach(::walk)
        }
        walk(composeRule.onRoot().fetchSemanticsNode())
        return out
    }

    private fun renderedCopy(): List<String> {
        val out = mutableListOf<String>()
        fun walk(node: androidx.compose.ui.semantics.SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.forEach { out += it }
            node.children.forEach(::walk)
        }
        walk(composeRule.onRoot().fetchSemanticsNode())
        return out
    }

}
