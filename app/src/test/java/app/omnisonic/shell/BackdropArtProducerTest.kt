package app.omnisonic.shell

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.omnisonic.feature.library.nowplaying.NowPlayingEntry
import app.omnisonic.feature.library.nowplaying.NowPlayingUiState
import app.omnisonic.feature.library.ui.BackdropArt
import app.omnisonic.feature.library.ui.BackdropArtCache
import app.omnisonic.feature.library.ui.BackdropArtSource
import app.omnisonic.feature.library.ui.NowPlayingScreen
import app.omnisonic.feature.library.ui.rememberBackdropArt
import app.omnisonic.core.model.style.StyleDecodeResult
import app.omnisonic.core.model.style.StyleDecoder
import app.omnisonic.playback.api.queue.RepeatMode
import app.omnisonic.provider.api.CoverImageKey
import app.omnisonic.style.AlbumArtBackdropLayer
import app.omnisonic.style.BackdropPaintSource
import app.omnisonic.style.BackdropStack
import app.omnisonic.style.BackdropSurface
import app.omnisonic.style.DefaultBackdropStacks
import app.omnisonic.style.DefaultStyleTokens
import app.omnisonic.style.EffectsQuality
import app.omnisonic.style.OmnisonicTheme
import app.omnisonic.style.StyleTokenResolver
import app.omnisonic.style.renderPlan
import app.omnisonic.style.requiresArt
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * T8E1-001/005/101 through the production producer: a decoded cover is never
 * discarded for lacking a tint, cancellation/transient failures never poison
 * the cache, extraction runs off Main, and art-free stacks ask for no artwork.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackdropArtProducerTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "backdrop-io")
    }
    private val io = executor.asCoroutineDispatcher()

    @After
    fun tearDown() {
        executor.shutdownNow()
    }

    /**
     * Waits for work that hops to a real I/O thread. Compose's own `waitUntil`
     * spins the virtual frame clock without yielding real time, so a background
     * executor would never run inside it.
     */
    private fun awaitCondition(timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (System.nanoTime() < deadline) {
            composeRule.waitForIdle()
            if (condition()) return
            Thread.sleep(10)
        }
        throw AssertionError("condition not met within $timeoutMs ms")
    }

    private class MutableSource : BackdropArtSource {
        var onLoad: suspend (CoverImageKey) -> ImageBitmap? = { null }
        override suspend fun load(context: Context, cover: CoverImageKey): ImageBitmap? =
            onLoad(cover)
    }

    private fun bitmap(color: Color, size: Int = 8): ImageBitmap {
        val image = ImageBitmap(size, size)
        Canvas(image).drawRect(
            left = 0f,
            top = 0f,
            right = size.toFloat(),
            bottom = size.toFloat(),
            paint = Paint().apply { this.color = color },
        )
        return image
    }

    private fun planFor(art: BackdropArt): BackdropPaintSource =
        BackdropStack(layers = listOf(AlbumArtBackdropLayer(alpha = 1f)))
            .renderPlan(
                quality = EffectsQuality.HIGH,
                apiLevel = 34,
                artColor = art.color,
                hasArtBitmap = art.bitmap != null,
            )
            .paints
            .single()
            .source

    @Test
    fun colourlessCoversKeepTheirBitmap() {
        val cache = BackdropArtCache()
        val source = MutableSource()
        var latest: BackdropArt = BackdropArt.None
        var cover by mutableStateOf<CoverImageKey?>(null)
        composeRule.setContent {
            val art = rememberBackdropArt(
                cover = cover,
                cache = cache,
                ioDispatcher = io,
                source = source,
            )
            SideEffect { latest = art }
            Box {}
        }

        for ((index, color) in listOf(
            Color.Black,
            Color.White,
            Color(0xFFFAFAFA),
        ).withIndex()) {
            cache.clear()
            source.onLoad = { bitmap(color) }
            cover = CoverImageKey(providerId = 1, imageId = "colourless-$index")
            awaitCondition {
                latest.bitmap != null && latest.color == null
            }

            assertThat(latest.bitmap).isNotNull()
            assertThat(latest.color).isNull()
            assertThat(planFor(latest)).isEqualTo(BackdropPaintSource.ART_BITMAP)
            assertThat(latest.luminanceUpperBound).isNotNull()
        }
    }

    @Test
    fun aMissingSampleStillUsesThePlaceholder() {
        val cache = BackdropArtCache()
        val source = MutableSource()
        var calls = 0
        var latest: BackdropArt = BackdropArt.None
        val cover by mutableStateOf(CoverImageKey(providerId = 1, imageId = "missing"))
        source.onLoad = {
            calls += 1
            null
        }
        composeRule.setContent {
            val art = rememberBackdropArt(cover, cache, io, source)
            SideEffect { latest = art }
            Box {}
        }

        // Await real settlement: every attempt ran and the producer published the
        // placeholder. The old wait on an initially-true cache size proved nothing.
        awaitCondition { calls == 2 && latest.bitmap == null }

        assertThat(latest.bitmap).isNull()
        assertThat(planFor(latest)).isEqualTo(BackdropPaintSource.ART_PLACEHOLDER)
        assertThat(cache.size()).isEqualTo(0)
    }

    /** A Coil-shaped failure is a null result, not a thrown exception. */
    private fun surfacePixel(): Color {
        val bitmap = captureContent()
        val bounds = composeRule.onNodeWithTag("produced-art").fetchSemanticsNode().boundsInRoot
        val x = (bounds.left + bounds.width / 2f).toInt().coerceIn(0, bitmap.width - 1)
        val y = (bounds.top + bounds.height / 2f).toInt().coerceIn(0, bitmap.height - 1)
        return Color(bitmap.getPixel(x, y))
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

    @Test
    fun aCoilErrorResultIsRetriedAndTheBitmapReachesTheSurface() {
        val cache = BackdropArtCache()
        val source = MutableSource()
        var calls = 0
        source.onLoad = {
            calls += 1
            if (calls == 1) null else bitmap(Color(0xFF00FF44))
        }
        var latest: BackdropArt = BackdropArt.None
        val cover by mutableStateOf(CoverImageKey(providerId = 1, imageId = "coil-error"))
        val stack = BackdropStack(layers = listOf(AlbumArtBackdropLayer(alpha = 1f)))
        composeRule.setContent {
            val tokens = DefaultStyleTokens.copy(
                effects = DefaultStyleTokens.effects.copy(
                    backdropStack = stack,
                    backdropLegibilityShield = false,
                    backdropOverlayAlpha = 0f,
                ),
            )
            OmnisonicTheme(tokens = tokens) {
                val art = rememberBackdropArt(cover, cache, io, source)
                SideEffect { latest = art }
                Box(Modifier.size(100.dp).testTag("produced-art")) {
                    BackdropSurface(
                        modifier = Modifier.matchParentSize(),
                        stack = stack,
                        artColor = art.color,
                        artBitmap = art.bitmap,
                        artLuminanceBound = art.luminanceUpperBound,
                    )
                }
            }
        }

        // One unsuccessful sample must consume an attempt, not settle the layer.
        awaitCondition { calls == 2 && latest.bitmap != null }

        assertThat(planFor(latest)).isEqualTo(BackdropPaintSource.ART_BITMAP)
        val pixel = surfacePixel()
        assertThat(pixel.green).isGreaterThan(0.9f)
        assertThat(pixel.red).isLessThan(0.1f)
        assertThat(cache.get(cover.cacheKey)).isEqualTo(latest)
    }

    @Test
    fun aFailedSampleRetriesAfterLeavingAndReturning() {
        val cache = BackdropArtCache()
        val source = MutableSource()
        var calls = 0
        source.onLoad = {
            calls += 1
            if (calls <= 2) null else bitmap(Color(0xFF3366CC))
        }
        var latest: BackdropArt = BackdropArt.None
        var cover by mutableStateOf<CoverImageKey?>(CoverImageKey(providerId = 1, imageId = "revisit"))
        composeRule.setContent {
            val art = rememberBackdropArt(cover, cache, io, source)
            SideEffect { latest = art }
            Box {}
        }
        awaitCondition { calls == 2 && latest.bitmap == null }
        assertThat(cache.size()).isEqualTo(0)

        cover = null
        composeRule.waitForIdle()
        cover = CoverImageKey(providerId = 1, imageId = "revisit")
        awaitCondition { calls == 3 && latest.bitmap != null }

        assertThat(latest.color).isNotNull()
        assertThat(cache.get(CoverImageKey(providerId = 1, imageId = "revisit").cacheKey))
            .isEqualTo(latest)
    }

    @Test
    fun cancellingARequestWritesNoCacheEntryAndAReturnIssuesAFreshRequest() {
        val cache = BackdropArtCache()
        val source = MutableSource()
        val gate = CompletableDeferred<ImageBitmap?>()
        val calls = mutableListOf<CoverImageKey>()
        val coverA = CoverImageKey(providerId = 1, imageId = "a")
        val coverB = CoverImageKey(providerId = 1, imageId = "b")
        source.onLoad = { key ->
            calls += key
            if (key == coverA) gate.await() else bitmap(Color.Green)
        }
        var latest: BackdropArt = BackdropArt.None
        var cover by mutableStateOf<CoverImageKey?>(coverA)
        composeRule.setContent {
            val art = rememberBackdropArt(cover, cache, io, source)
            SideEffect { latest = art }
            Box {}
        }
        awaitCondition { calls.contains(coverA) }

        cover = coverB
        awaitCondition {
            latest.bitmap != null && latest.color != null
        }
        composeRule.waitForIdle()

        // The abandoned A request recorded nothing, not even a negative entry.
        assertThat(cache.get(coverA.cacheKey)).isNull()

        val requestsBefore = calls.count { it == coverA }
        cover = coverA
        awaitCondition {
            calls.count { it == coverA } > requestsBefore
        }
        gate.complete(null)
        composeRule.waitForIdle()
        assertThat(latest.bitmap).isNull()
    }

    @Test
    fun aLateCompletionCannotReplaceANewerRequest() {
        val cache = BackdropArtCache()
        val source = MutableSource()
        val gate = CompletableDeferred<ImageBitmap?>()
        val coverA = CoverImageKey(providerId = 1, imageId = "slow")
        val coverB = CoverImageKey(providerId = 1, imageId = "fast")
        val staleCompleted = AtomicBoolean(false)
        source.onLoad = { key ->
            if (key == coverA) {
                // A loader that ignores cancellation: the abandoned request still
                // finishes after the newer one has published.
                val stale = withContext(NonCancellable) { gate.await() }
                staleCompleted.set(true)
                stale
            } else {
                bitmap(Color.Green)
            }
        }
        var latest: BackdropArt = BackdropArt.None
        var cover by mutableStateOf<CoverImageKey?>(coverA)
        composeRule.setContent {
            val art = rememberBackdropArt(cover, cache, io, source)
            SideEffect { latest = art }
            Box {}
        }

        cover = coverB
        awaitCondition {
            latest.bitmap != null && latest.color != null
        }
        val green = latest

        gate.complete(bitmap(Color.Red))
        awaitCondition { staleCompleted.get() }

        // The stale completion is neither painted nor cached as the answer for A.
        assertThat(latest).isEqualTo(green)
        assertThat(cache.get(coverA.cacheKey)).isNull()
    }

    @Test
    fun aTransientFailureIsRetriedAndThenCached() {
        val cache = BackdropArtCache()
        val source = MutableSource()
        var attempts = 0
        source.onLoad = {
            attempts += 1
            if (attempts == 1) throw IOException("transient") else bitmap(Color.Green)
        }
        var latest: BackdropArt = BackdropArt.None
        val cover by mutableStateOf(CoverImageKey(providerId = 1, imageId = "retry"))
        composeRule.setContent {
            val art = rememberBackdropArt(cover, cache, io, source)
            SideEffect { latest = art }
            Box {}
        }
        awaitCondition { latest.bitmap != null }

        assertThat(attempts).isEqualTo(2)
        assertThat(latest.color).isNotNull()
        assertThat(cache.get(cover.cacheKey)).isEqualTo(latest)
    }

    @Test
    fun decodingAndExtractionRunOffMain() {
        val cache = BackdropArtCache()
        val source = MutableSource()
        val threads = mutableListOf<String>()
        source.onLoad = {
            threads += Thread.currentThread().name
            bitmap(Color.Red)
        }
        var latest: BackdropArt = BackdropArt.None
        val cover by mutableStateOf(CoverImageKey(providerId = 1, imageId = "thread"))
        composeRule.setContent {
            val art = rememberBackdropArt(cover, cache, io, source)
            SideEffect { latest = art }
            Box {}
        }
        awaitCondition { latest.bitmap != null }

        val mainThread = Looper.getMainLooper().thread.name
        assertThat(threads).isNotEmpty()
        assertThat(threads.all { it.startsWith("backdrop-io") }).isTrue()
        assertThat(threads).doesNotContain(mainThread)
        // Extraction happened on that same off-Main pass.
        assertThat(latest.color).isNotNull()
    }

    @Test
    fun artFreeStacksAskForNoArtworkAndArtStacksDo() {
        val source = MutableSource()
        val calls = mutableListOf<CoverImageKey>()
        source.onLoad = { key ->
            calls += key
            bitmap(Color.Green)
        }
        var stack by mutableStateOf(DefaultBackdropStacks.SOLID)
        var cover by mutableStateOf(CoverImageKey(providerId = 1, imageId = "screen-0"))
        composeRule.setContent {
            val tokens = DefaultStyleTokens.copy(
                effects = DefaultStyleTokens.effects.copy(backdropStack = stack),
            )
            OmnisonicTheme(tokens = tokens) {
                NowPlayingScreen(
                    state = NowPlayingUiState(
                        entry = NowPlayingEntry(
                            queueItemId = 1,
                            title = "Night Ride",
                            artistName = "The Late Shift",
                            cover = cover,
                        ),
                        isPlaying = true,
                        positionMs = 0,
                        durationMs = 200_000,
                        repeatMode = RepeatMode.ALL,
                    ),
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onSeek = {},
                    onToggleShuffle = {},
                    onCycleRepeat = {},
                    onCollapse = {},
                    onOpenQueue = {},
                    onOpenLibrary = {},
                    backdropArtSource = source,
                    backdropArtDispatcher = io,
                )
            }
        }

        for (preset in listOf(
            DefaultBackdropStacks.SOLID,
            DefaultBackdropStacks.GRADIENT,
            DefaultBackdropStacks.CARD,
            DefaultBackdropStacks.FULL_BAR,
        )) {
            stack = preset
            composeRule.waitForIdle()
            assertThat(calls).isEmpty()
        }

        for ((index, preset) in listOf(
            DefaultBackdropStacks.SUBTLE,
            DefaultBackdropStacks.ART_BLURRED,
        ).withIndex()) {
            // A fresh cover, so the cache cannot satisfy the request instead.
            cover = CoverImageKey(providerId = 1, imageId = "screen-${index + 1}")
            stack = preset
            awaitCondition { calls.isNotEmpty() }
            calls.clear()
        }
    }

    private fun producedArtScreen(
        cache: BackdropArtCache,
        source: BackdropArtSource,
        onArt: (BackdropArt) -> Unit,
    ) {
        val stack = BackdropStack(layers = listOf(AlbumArtBackdropLayer(alpha = 1f)))
        val cover = CoverImageKey(providerId = 1, imageId = "colourless")
        composeRule.setContent {
            val tokens = DefaultStyleTokens.copy(
                effects = DefaultStyleTokens.effects.copy(
                    backdropStack = stack,
                    backdropLegibilityShield = false,
                    backdropOverlayAlpha = 0f,
                ),
            )
            OmnisonicTheme(tokens = tokens) {
                val art = rememberBackdropArt(cover, cache, io, source)
                SideEffect { onArt(art) }
                Box(Modifier.size(100.dp).testTag("produced-art")) {
                    BackdropSurface(
                        modifier = Modifier.matchParentSize(),
                        stack = stack,
                        artColor = art.color,
                        artBitmap = art.bitmap,
                        artLuminanceBound = art.luminanceUpperBound,
                    )
                }
            }
        }
    }

    @Test
    fun aColourlessProducedSamplePaintsTheBitmapInsteadOfThePlaceholder() {
        val cache = BackdropArtCache()
        val source = MutableSource().apply { onLoad = { bitmap(Color.White) } }
        var latest: BackdropArt = BackdropArt.None
        producedArtScreen(cache, source) { latest = it }
        awaitCondition { latest.bitmap != null && latest.color == null }

        // The placeholder's brightest stop is surfaceContainerHigh, which is dark;
        // a near-white painted centre can only be the produced sample.
        assertThat(DefaultStyleTokens.colors.surfaceContainerHigh.luminance()).isLessThan(0.4f)
        val pixel = surfacePixel()
        assertThat(pixel.red).isGreaterThan(0.9f)
        assertThat(pixel.green).isGreaterThan(0.9f)
        assertThat(pixel.blue).isGreaterThan(0.9f)
        assertThat(planFor(latest)).isEqualTo(BackdropPaintSource.ART_BITMAP)
    }

    @Test
    fun theArtworkPlayerProductionRenderPaintsAProducedCoverSample() {
        val decoded = StyleDecoder.decode(
            File("../style/src/main/assets/styles/builtin-player-artwork.json").readText(),
        )
        assertThat(decoded).isInstanceOf(StyleDecodeResult.Decoded::class.java)
        val tokens = StyleTokenResolver.resolve((decoded as StyleDecodeResult.Decoded).document)

        val cache = BackdropArtCache.shared
        val cover = CoverImageKey(providerId = 1, imageId = "artwork-player-sample")
        cache.clear()
        val source = MutableSource().apply { onLoad = { bitmap(Color(0xFFFF2020)) } }
        composeRule.setContent {
            OmnisonicTheme(tokens = tokens) {
                NowPlayingScreen(
                    state = NowPlayingUiState(
                        entry = NowPlayingEntry(
                            queueItemId = 1,
                            title = "Night Ride",
                            artistName = "The Late Shift",
                            cover = cover,
                        ),
                        isPlaying = true,
                        positionMs = 0,
                        durationMs = 200_000,
                        repeatMode = RepeatMode.ALL,
                    ),
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onSeek = {},
                    onToggleShuffle = {},
                    onCycleRepeat = {},
                    onCollapse = {},
                    onOpenQueue = {},
                    onOpenLibrary = {},
                    backdropArtSource = source,
                    backdropArtDispatcher = io,
                )
            }
        }
        awaitCondition { cache.get(cover.cacheKey)?.bitmap != null }
        composeRule.waitForIdle()

        // The red sample is the whole art backdrop; the layered scrim keeps it
        // red-dominant. Mean over the bottom-left region avoids a single control.
        val image = captureContent()
        val xEnd = (image.width * 0.2f).toInt()
        val yStart = (image.height * 0.75f).toInt()
        var red = 0f
        var blue = 0f
        var count = 0
        for (y in yStart until image.height step 7) {
            for (x in 0 until xEnd step 7) {
                val pixel = Color(image.getPixel(x, y))
                red += pixel.red
                blue += pixel.blue
                count += 1
            }
        }
        assertThat(count).isGreaterThan(0)
        assertWithMessage("mean red ${red / count} vs blue ${blue / count}")
            .that(red / count)
            .isGreaterThan(blue / count + 0.05f)
    }
}
