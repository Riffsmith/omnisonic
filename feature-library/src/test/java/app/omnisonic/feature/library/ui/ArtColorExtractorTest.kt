package app.omnisonic.feature.library.ui

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/** Pins the pure cover-colour extraction and the per-cover art cache (D-101). */
class ArtColorExtractorTest {

    private fun argb(alpha: Int, red: Int, green: Int, blue: Int): Int =
        (alpha shl 24) or (red shl 16) or (green shl 8) or blue

    @Test
    fun theDominantSaturatedColourWinsOverGreyPixels() {
        val grey = (0 until 40).map { argb(0xFF, 118, 118, 118) }
        val red = (0 until 12).map { argb(0xFF, 200, 30, 30) }

        val color = ArtColorExtractor.dominantColor((grey + red).toIntArray())

        assertThat(color).isNotNull()
        requireNotNull(color)
        assertThat(color.red).isWithin(0.1f).of(200f / 255f)
        assertThat(color.green).isWithin(0.1f).of(30f / 255f)
        assertThat(color.blue).isWithin(0.1f).of(30f / 255f)
    }

    @Test
    fun translucentAndExtremeLuminancePixelsAreIgnored() {
        val pixels = intArrayOf(
            argb(0x20, 255, 0, 0),
            argb(0xFF, 0, 0, 0),
            argb(0xFF, 255, 255, 255),
        )

        assertThat(ArtColorExtractor.dominantColor(pixels)).isNull()
        assertThat(ArtColorExtractor.dominantColor(IntArray(0))).isNull()
    }

    @Test
    fun aSingleUsableColourResolvesToThatColour() {
        val color = ArtColorExtractor.dominantColor(intArrayOf(argb(0xFF, 40, 90, 160)))

        assertThat(color).isEqualTo(Color(red = 40, green = 90, blue = 160))
    }

    @Test
    fun theArtCacheEvictsTheLeastRecentlyUsedCover() {
        val cache = BackdropArtCache(capacity = 2)
        val first = BackdropArt(bitmap = null, color = Color.Red)
        val second = BackdropArt(bitmap = null, color = Color.Green)
        val third = BackdropArt(bitmap = null, color = Color.Blue)

        cache.put("cover:a", first)
        cache.put("cover:b", second)
        cache.get("cover:a")
        cache.put("cover:c", third)

        assertThat(cache.get("cover:a")).isEqualTo(first)
        assertThat(cache.get("cover:b")).isNull()
        assertThat(cache.get("cover:c")).isEqualTo(third)
        assertThat(cache.size()).isEqualTo(2)
        assertThat(cache.get(null)).isNull()
    }
}
