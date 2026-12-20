package app.omnisonic.feature.library.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import app.omnisonic.provider.api.CoverImageKey
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.pow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * The album-art handoff into `BackdropSurface` (D-101): a small cover sample for
 * the ALBUM_ART layer, the dominant colour for gradients and the legibility
 * shield, and [luminanceUpperBound] — the brightest opaque pixel of the sample,
 * which the shield measures instead of the dominant tint (T8E1-004).
 *
 * A successfully decoded sample always keeps its [bitmap] (T8E1-001): a cover
 * whose pixels carry no usable tint (solid black, solid white, near-neutral)
 * has `color = null` but still paints `ART_BITMAP`. [None] is reserved for an
 * absent or unloadable bitmap, which the renderer paints as its documented
 * placeholder.
 */
data class BackdropArt(
    val bitmap: ImageBitmap?,
    val color: Color?,
    val luminanceUpperBound: Float? = null,
) {
    companion object {
        val None = BackdropArt(bitmap = null, color = null)
    }
}

/**
 * Dominant-colour extraction over ARGB pixels. Buckets are 4-bit per channel,
 * translucent/very dark/very light pixels are ignored (they carry no usable
 * tint), and the winner is weighted by saturation so a small vivid region beats
 * a large grey one. Pure: the cover producer and its tests call it directly.
 */
object ArtColorExtractor {
    private const val MIN_ALPHA = 0x80
    private const val MIN_LUMINANCE = 0.08f
    private const val MAX_LUMINANCE = 0.94f

    fun dominantColor(pixels: IntArray): Color? {
        if (pixels.isEmpty()) return null
        val buckets = HashMap<Int, Bucket>()
        for (pixel in pixels) {
            if (((pixel ushr 24) and 0xFF) < MIN_ALPHA) continue
            val red = (pixel shr 16) and 0xFF
            val green = (pixel shr 8) and 0xFF
            val blue = pixel and 0xFF
            val luminance = (0.2126f * red + 0.7152f * green + 0.0722f * blue) / 255f
            if (luminance < MIN_LUMINANCE || luminance > MAX_LUMINANCE) continue
            val key = ((red shr 4) shl 8) or ((green shr 4) shl 4) or (blue shr 4)
            buckets.getOrPut(key) { Bucket() }.add(red, green, blue)
        }
        if (buckets.isEmpty()) return null
        // Neutral buckets are common in cover art; a saturated region carries the
        // tint, so saturation outweighs raw pixel count.
        val best = buckets.values.maxWithOrNull(
            compareBy<Bucket> { it.count * (0.25f + 3f * it.saturation()) }
                .thenBy { it.count },
        ) ?: return null
        return Color(
            red = best.red / best.count,
            green = best.green / best.count,
            blue = best.blue / best.count,
        )
    }

    fun dominantColor(bitmap: ImageBitmap): Color? = dominantColor(bitmap.toPixelMap().buffer)

    private class Bucket {
        var count = 0
        var red = 0
        var green = 0
        var blue = 0

        fun add(r: Int, g: Int, b: Int) {
            count += 1
            red += r
            green += g
            blue += b
        }

        fun saturation(): Float {
            val r = red / count.toFloat()
            val g = green / count.toFloat()
            val b = blue / count.toFloat()
            val max = max(r, max(g, b))
            val min = minOf(r, minOf(g, b))
            return if (max <= 0f) 0f else (max - min) / max
        }
    }

}

/**
 * The brightest sRGB-relative luminance among the sample's opaque pixels
 * (T8E1-004). `null` for an empty/fully transparent sample. A single global
 * scrim must cover the brightest region behind text, not the average tint, so
 * this is the value the shield measures.
 */
object BackdropLuminance {

    fun upperBound(pixels: IntArray): Float? {
        var bound: Float? = null
        for (pixel in pixels) {
            if (((pixel ushr 24) and 0xFF) < 0x80) continue
            val luminance = relativeLuminance(
                red = (pixel shr 16) and 0xFF,
                green = (pixel shr 8) and 0xFF,
                blue = pixel and 0xFF,
            )
            if (bound == null || luminance > bound) bound = luminance
        }
        return bound
    }

    private fun relativeLuminance(red: Int, green: Int, blue: Int): Float =
        0.2126f * linearize(red) + 0.7152f * linearize(green) + 0.0722f * linearize(blue)

    private fun linearize(channel: Int): Float {
        val value = channel / 255f
        return if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).pow(2.4f)
    }
}

/** Small LRU of extracted art keyed by [CoverImageKey.cacheKey]. */
class BackdropArtCache(private val capacity: Int = DEFAULT_CAPACITY) {
    private val entries = object : LinkedHashMap<String, BackdropArt>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BackdropArt>?): Boolean =
            size > capacity
    }

    @Synchronized
    fun get(key: String?): BackdropArt? = key?.let(entries::get)

    @Synchronized
    fun put(key: String, art: BackdropArt) {
        entries[key] = art
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }

    @Synchronized
    fun size(): Int = entries.size

    companion object {
        private const val DEFAULT_CAPACITY = 16
        val shared = BackdropArtCache()
    }
}

/** How a cover sample is produced; injectable so the producer's contract is testable. */
fun interface BackdropArtSource {
    suspend fun load(context: Context, cover: CoverImageKey): ImageBitmap?
}

/** The production source: one 96 px software sample from the app's Coil loader. */
object CoilBackdropArtSource : BackdropArtSource {
    override suspend fun load(context: Context, cover: CoverImageKey): ImageBitmap? {
        val request = ImageRequest.Builder(context)
            .data(cover)
            .size(ART_SAMPLE_EDGE_PX, ART_SAMPLE_EDGE_PX)
            .allowHardware(false)
            .build()
        val result = SingletonImageLoader.get(context).execute(request)
        val image = (result as? SuccessResult)?.image ?: return null
        return (image as? BitmapImage)?.bitmap?.asImageBitmap()
    }
}

private const val ART_SAMPLE_EDGE_PX = 96

/** Total attempts for one request before the art layer settles on the placeholder. */
private const val ART_LOAD_ATTEMPTS = 2

/**
 * Produces the backdrop cover sample for [cover] and caches it per cover key.
 *
 * Contract (T8E1-001/005/101):
 * - a decoded sample is kept even when no tint can be extracted;
 * - decoding and pixel readback (colour + luminance bound) run on
 *   [ioDispatcher], never Main;
 * - cancellation is rethrown and writes nothing — no `None` is cached for a
 *   request that was abandoned, and a key change publishes through a
 *   generation guard so a stale completion cannot replace a newer request;
 * - an unsuccessful sample consumes an attempt and is retried up to
 *   [ART_LOAD_ATTEMPTS]; Coil's `ErrorResult` and a missing cover both arrive as
 *   a null bitmap, so both are retried rather than guessed apart. Nothing is
 *   cached for them, so a later visit can try again; after the budget the layer
 *   settles on the placeholder.
 */
@Composable
fun rememberBackdropArt(
    cover: CoverImageKey?,
    cache: BackdropArtCache = BackdropArtCache.shared,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    source: BackdropArtSource = CoilBackdropArtSource,
    attempts: Int = ART_LOAD_ATTEMPTS,
): BackdropArt {
    val context = LocalContext.current
    val key = cover?.cacheKey
    var art by remember(key) { mutableStateOf(cache.get(key) ?: BackdropArt.None) }
    val generation = remember { AtomicLong() }
    LaunchedEffect(key, source, attempts) {
        val ticket = generation.incrementAndGet()
        if (cover == null) {
            art = BackdropArt.None
            return@LaunchedEffect
        }
        cache.get(cover.cacheKey)?.let { cached ->
            art = cached
            return@LaunchedEffect
        }
        var attempt = 0
        while (attempt < attempts) {
            val loaded = try {
                withContext(ioDispatcher) {
                    val bitmap = source.load(context, cover) ?: return@withContext null
                    val pixels = bitmap.toPixelMap().buffer
                    BackdropArt(
                        bitmap = bitmap,
                        color = ArtColorExtractor.dominantColor(pixels),
                        luminanceUpperBound = BackdropLuminance.upperBound(pixels),
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                null
            }
            // Publishing must happen on the composition's dispatcher and only if
            // this request is still the newest one for the current key.
            ensureActive()
            if (generation.get() != ticket) return@LaunchedEffect
            // T8R-E3: no held bitmap is an unsuccessful sample, whether the load
            // threw, Coil returned an error result or the cover is absent. Retry
            // within the budget; never cache it as a negative.
            if (loaded?.bitmap == null) {
                attempt += 1
                continue
            }
            cache.put(cover.cacheKey, loaded)
            art = loaded
            return@LaunchedEffect
        }
        art = BackdropArt.None
    }
    return art
}
