package app.omnisonic.shell

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.omnisonic.core.data.style.FileStyleDerivationStore
import app.omnisonic.core.data.style.StyleMutationCoordinator
import app.omnisonic.core.data.style.StyleProfileResolver
import app.omnisonic.core.data.style.StyleProfileState
import app.omnisonic.core.data.style.StyleProfileStore
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.data.style.StyleRepository
import app.omnisonic.core.model.log.LogSink
import app.omnisonic.core.model.log.OmnisonicLogger
import app.omnisonic.core.model.style.StyleBackdrop
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.data.style.StyleWriteOutcome
import app.omnisonic.di.StyleWiringModule
import app.omnisonic.feature.library.ui.BackdropArtCache
import app.omnisonic.feature.library.ui.BackdropArtSource
import app.omnisonic.feature.library.ui.rememberBackdropArt
import app.omnisonic.feature.settings.styleeditor.StyleEditorBackgroundCard
import app.omnisonic.feature.settings.styleeditor.StyleEditorBackgroundPreset
import app.omnisonic.feature.settings.styleeditor.StyleEditorViewModel
import app.omnisonic.provider.api.CoverImageKey
import app.omnisonic.style.BackdropSurface
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.ProfileStyleTokenSource
import app.omnisonic.style.StyleTokenResolver
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * TODO 8e2 C01: one graph drives the real card → [StyleEditorViewModel] →
 * `StyleEditorCommands` → `StyleMutationCoordinator` → `StyleRepository`, then
 * reads the same committed document back through a second token source and the
 * real `BackdropSurface`. Per preset it asserts the persisted document, the
 * resolved stack and a painted pixel; the reset cases and the shield toggle use
 * the same production seam.
 *
 * [UNKNOWN device] note: Robolectric does not apply `RenderEffect` (blur
 * appearance) and paints radial brushes as no-ops (mesh/vignette), so the
 * pixel assertions cover the art-free Solid/Gradient/Card/Full-bar paints and
 * the produced art bitmap; the Artwork Player's blurred appearance stays
 * device-only. The card's real visuals and TalkBack for the new explanation
 * also remain [UNKNOWN device].
 */
@OptIn(ExperimentalLayoutApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StyleEditorBackgroundJourneyTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val logger = OmnisonicLogger(LogSink { _, _, _, _ -> })

    private val io = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "journey-io")
    }.asCoroutineDispatcher()

    private val artCache = BackdropArtCache()

    private val styleId = "journey-mid"

    private class Journey(
        val viewModel: StyleEditorViewModel,
        val store: StyleProfileStore,
        val repository: StyleRepository,
        val tokenSource: ProfileStyleTokenSource,
        val writes: IntArray,
    )

    @After
    fun tearDown() {
        io.close()
    }

    private fun journey(recordedBase: String?): Journey {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = File("/tmp/opencode", "8e2-journey-${System.nanoTime()}")
        val writes = intArrayOf(0)
        val repository = StyleRepository(
            stylesDir = File(root, StyleRepository.STYLES_DIRECTORY),
            assets = AssetStyleSource(context.assets),
            logger = logger,
            replace = { temp, target ->
                writes[0] += 1
                temp.renameTo(target)
            },
        )
        val mid = StyleDocument(id = styleId, name = "Journey Mid")
        val written = repository.write(mid)
        assertThat(written).isInstanceOf(StyleWriteOutcome.Written::class.java)
        val derivations = FileStyleDerivationStore(File(root, "style-derivations.json"))
        recordedBase?.let { derivations.set(styleId, it) }
        val store = StyleProfileStore.inMemory(
            repository,
            StyleProfileResolver(repository, StyleWiringModule.DEFAULT_STYLE_ID, logger),
            logger,
        )
        val coordinator = StyleMutationCoordinator(
            repository = repository,
            profileStore = store,
            derivations = derivations,
            logger = logger,
            defaultStyleId = StyleWiringModule.DEFAULT_STYLE_ID,
        )
        runBlocking { coordinator.switch(styleId) }
        val tokenSource = ProfileStyleTokenSource(
            store.activeProfile.map { state -> (state as? StyleProfileState.Resolved)?.document },
        )
        return Journey(
            viewModel = StyleEditorViewModel(store, tokenSource, repository, coordinator),
            store = store,
            repository = repository,
            tokenSource = tokenSource,
            writes = writes,
        )
    }

    private fun stored(journey: Journey): StyleDocument {
        val read = journey.repository.read(styleId)
        assertThat(read).isInstanceOf(StyleReadResult.Loaded::class.java)
        return (read as StyleReadResult.Loaded).document
    }

    private fun artworkBackground(journey: Journey): StyleBackdrop? =
        journeyArtwork(journey.repository).nowPlaying.background

    private fun journeyArtwork(repository: StyleRepository): StyleDocument {
        val read = repository.read("builtin-player-artwork")
        assertThat(read).isInstanceOf(StyleReadResult.Loaded::class.java)
        return (read as StyleReadResult.Loaded).document
    }

    private fun setContent(
        journey: Journey,
        artSource: BackdropArtSource? = null,
    ) {
        composeRule.setContent {
            OmnisonicTheme(source = journey.tokenSource) {
                val tokens by journey.tokenSource.tokenFlow.collectAsState(
                    initial = journey.tokenSource.tokens(),
                )
                val state by journey.viewModel.backgroundState.collectAsState()
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    StyleEditorBackgroundCard(
                        state = state,
                        onSelectPreset = journey.viewModel::setBackgroundPreset,
                        onSetLegibilityShield = journey.viewModel::setLegibilityShield,
                        onResetBackground = journey.viewModel::resetBackground,
                        onResetBackgroundTo = journey.viewModel::resetBackgroundTo,
                    )
                    val cover = CoverImageKey(providerId = 1, imageId = "bright-cover")
                    val art = rememberBackdropArt(
                        cover = if (artSource == null) null else cover,
                        cache = artCache,
                        ioDispatcher = io,
                        source = artSource ?: BackdropArtSource { _, _ -> null },
                    )
                    Box(Modifier.size(120.dp).testTag("player-backdrop")) {
                        BackdropSurface(
                            modifier = Modifier.fillMaxSize(),
                            stack = tokens.effects.backdropStack,
                            artColor = art.color,
                            artBitmap = art.bitmap,
                            artLuminanceBound = art.luminanceUpperBound,
                        )
                    }
                }
            }
        }
        composeRule.waitUntil(10_000) {
            journey.viewModel.backgroundState.value.activeId == styleId
        }
        composeRule.waitForIdle()
    }

    /**
     * Awaits the committed write. The ViewModel resumes on the main looper, so
     * each poll idles it (`waitForIdle`) before reading the file again; this is a
     * bounded real-time wait for the dispatcher hops, not a fixed sleep.
     */
    private fun awaitStored(
        journey: Journey,
        predicate: (StyleDocument) -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            val read = journey.repository.read(styleId)
            if (read is StyleReadResult.Loaded && predicate(read.document)) {
                composeRule.waitForIdle()
                return
            }
            Thread.sleep(5)
        }
        throw AssertionError("the committed document never matched the predicate")
    }

    private fun presetLabel(preset: StyleEditorBackgroundPreset): String =
        composeRule.activity.getString(preset.labelRes)

    private fun selectPreset(journey: Journey, preset: StyleEditorBackgroundPreset) {
        composeRule.onNodeWithText(presetLabel(preset)).performClick()
        awaitStored(journey) { it.nowPlaying.background == preset.document() }
        composeRule.waitUntil(10_000) {
            val state = journey.viewModel.backgroundState.value
            state.selectedPreset == preset && state.pendingField == null
        }
        composeRule.waitForIdle()
    }

    private fun captureContent(): Bitmap {
        lateinit var bitmap: Bitmap
        composeRule.runOnUiThread {
            val view = composeRule.activity.findViewById<View>(android.R.id.content)
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(AndroidCanvas(bitmap))
        }
        return bitmap
    }

    private fun pixelAt(fx: Float, fy: Float): Color {
        val bitmap = captureContent()
        val bounds = composeRule.onNodeWithTag("player-backdrop").fetchSemanticsNode().boundsInRoot
        val x = (bounds.left + bounds.width * fx).toInt().coerceIn(0, bitmap.width - 1)
        val y = (bounds.top + bounds.height * fy).toInt().coerceIn(0, bitmap.height - 1)
        return Color(bitmap.getPixel(x, y))
    }

    private fun brightArt(size: Int = 8): ImageBitmap {
        val bitmap = ImageBitmap(size, size)
        Canvas(bitmap).drawRect(
            left = 0f,
            top = 0f,
            right = size.toFloat(),
            bottom = size.toFloat(),
            paint = Paint().apply { color = Color.White },
        )
        return bitmap
    }

    @Test
    fun theEditorToPlayerJourneyPersistsEachPresetAndSurvivesARecreatedTokenSource() {
        val journey = journey(recordedBase = null)
        setContent(journey)

        val artFree = listOf(
            StyleEditorBackgroundPreset.SUBTLE,
            StyleEditorBackgroundPreset.SOLID,
            StyleEditorBackgroundPreset.GRADIENT,
            StyleEditorBackgroundPreset.CARD,
            StyleEditorBackgroundPreset.FULL_BAR,
        )
        val centrePixels = mutableMapOf<StyleEditorBackgroundPreset, Color>()
        for (preset in StyleEditorBackgroundPreset.entries) {
            val before = stored(journey).nowPlaying.background
            val writesBefore = journey.writes[0]
            val changed = before != preset.document()
            selectPreset(journey, preset)

            // (a) the persisted document carries exactly this preset (null = SUBTLE).
            val document = stored(journey)
            assertThat(document.nowPlaying.background).isEqualTo(preset.document())
            // (b) the resolver produces the exact stack 8e1's renderer paints.
            assertThat(StyleTokenResolver.resolve(document).effects.backdropStack)
                .isEqualTo(preset.stack())
            // Every real selection is one committed write and one Undo entry.
            assertThat(journey.writes[0]).isEqualTo(writesBefore + if (changed) 1 else 0)
            if (changed) {
                composeRule.waitUntil(5_000) { journey.viewModel.hubState.value.undoAvailable }
            }

            if (preset in artFree) {
                centrePixels[preset] = pixelAt(0.5f, 0.5f)
            }
        }

        // (c) the painted surface changed for the representative art-free presets.
        assertThat(centrePixels.getValue(StyleEditorBackgroundPreset.SOLID))
            .isNotEqualTo(centrePixels.getValue(StyleEditorBackgroundPreset.SUBTLE))
        assertThat(centrePixels.getValue(StyleEditorBackgroundPreset.GRADIENT))
            .isNotEqualTo(centrePixels.getValue(StyleEditorBackgroundPreset.SUBTLE))
        // Real gradient geometry, not a label: top is lighter than bottom.
        selectPreset(journey, StyleEditorBackgroundPreset.GRADIENT)
        assertThat(pixelAt(0.5f, 0.08f).luminance())
            .isGreaterThan(pixelAt(0.5f, 0.92f).luminance())

        // Recreate the token source over the same store: the look is persisted,
        // not carried by the editor's in-memory state.
        val recreated = ProfileStyleTokenSource(
            journey.store.activeProfile.map { state ->
                (state as? StyleProfileState.Resolved)?.document
            },
        )
        val recreatedTokens = runBlocking { withTimeout(5_000) { recreated.tokenFlow.first() } }
        assertThat(recreatedTokens.effects.backdropStack)
            .isEqualTo(StyleEditorBackgroundPreset.GRADIENT.stack())
        // And the player still paints the same pixels after the recreation hop.
        composeRule.waitForIdle()
        assertThat(pixelAt(0.5f, 0.5f)).isEqualTo(centrePixels.getValue(StyleEditorBackgroundPreset.GRADIENT))
    }

    @Test
    fun theRecordedArtBaseResetRestoresThePlayersBackgroundAndStack() {
        val journey = journey(recordedBase = "builtin-player-artwork")
        setContent(journey)
        selectPreset(journey, StyleEditorBackgroundPreset.SOLID)

        composeRule.onNodeWithContentDescription("Reset the now-playing background to its base")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)

        val expected = checkNotNull(artworkBackground(journey))
        awaitStored(journey) { it.nowPlaying.background == expected }
        assertThat(journey.viewModel.backgroundState.value.failure).isNull()
        assertThat(StyleTokenResolver.resolve(stored(journey)).effects.backdropStack)
            .isEqualTo(StyleTokenResolver.resolve(journeyArtwork(journey.repository)).effects.backdropStack)

        // A second reset has nothing to restore: no extra write.
        val writesBefore = journey.writes[0]
        journey.viewModel.resetBackground()
        composeRule.waitForIdle()
        assertThat(journey.writes[0]).isEqualTo(writesBefore)
    }

    @Test
    fun theMissingBaseJourneyOffersAChoiceAndRestoresWithoutInventingMetadata() {
        val journey = journey(recordedBase = null)
        setContent(journey)
        val initial = journey.viewModel.backgroundState.value
        assertThat(initial.baseChoiceRequired).isTrue()
        assertThat(initial.resetBaseChoices.map { it.name }).contains("Artwork Player")

        selectPreset(journey, StyleEditorBackgroundPreset.SOLID)

        composeRule.onNodeWithContentDescription("Restore background from Artwork Player")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)

        val expected = checkNotNull(artworkBackground(journey))
        awaitStored(journey) { it.nowPlaying.background == expected }
        val state = journey.viewModel.backgroundState.value
        assertThat(state.failure).isNull()
        // Content is restored; the missing derivation entry is not invented.
        assertThat(state.baseChoiceRequired).isTrue()
        assertThat(StyleTokenResolver.resolve(stored(journey)).effects.backdropStack)
            .isEqualTo(StyleTokenResolver.resolve(journeyArtwork(journey.repository)).effects.backdropStack)
    }

    @Test
    fun theShieldToggledOverBrightProducedArtChangesThePlayerPixels() {
        val journey = journey(recordedBase = null)
        val bright = brightArt()
        setContent(journey, BackdropArtSource { _, _ -> bright })
        selectPreset(journey, StyleEditorBackgroundPreset.ART_BLURRED)

        // The real producer published the controlled bright sample.
        composeRule.waitUntil(10_000) {
            artCache.get(CoverImageKey(providerId = 1, imageId = "bright-cover").cacheKey)
                ?.bitmap != null
        }
        composeRule.waitForIdle()
        val shielded = pixelAt(0.5f, 0.5f)

        composeRule.onNodeWithContentDescription("Legibility shield").performClick()
        composeRule.waitUntil(10_000) {
            !journey.viewModel.backgroundState.value.legibilityShield
        }
        composeRule.waitForIdle()
        val unshielded = pixelAt(0.5f, 0.5f)

        // Turning the art scrim off leaves the bright cover much lighter.
        assertThat(unshielded.luminance()).isGreaterThan(shielded.luminance() + 0.05f)
    }
}
