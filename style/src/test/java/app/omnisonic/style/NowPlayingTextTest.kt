package app.omnisonic.style

import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleExpandedPlayer
import app.omnisonic.core.model.style.StyleNowPlaying
import app.omnisonic.core.model.style.StyleTemplateValues
import app.omnisonic.core.model.style.StyleTextBlock
import app.omnisonic.core.model.style.StyleTextBlocks
import app.omnisonic.core.model.style.TextAlignment
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * TODO 8b: the resolved text of the 8a layout substitutes resolved values
 * through the pure template function — title/subtitle blocks and the fixed
 * top bar independently, missing values empty.
 */
class NowPlayingTextTest {

    private val values = StyleTemplateValues(title = "Night Ride", artist = "Aurora", album = "Neon Sky")

    @Test
    fun `the default layout resolves its text and top bar from the values`() {
        val layout = resolveNowPlayingLayout(StyleNowPlaying())

        val compact = layout.compact.resolveText(values)
        assertThat(compact.title.text).isEqualTo("Night Ride")
        assertThat(compact.subtitle.text).isEqualTo("Aurora")
        assertThat(compact.topBarTitle.text).isEqualTo("Night Ride")
        assertThat(compact.topBarSubtitle.text).isEqualTo("Aurora")
        assertThat(compact.title.alignment).isEqualTo(TextAlignment.START)
        assertThat(compact.title.maxLines).isEqualTo(1)

        val portrait = layout.expanded.portrait.resolveText(values)
        assertThat(portrait.title.text).isEqualTo("Night Ride")
        assertThat(portrait.title.alignment).isEqualTo(TextAlignment.CENTER)
        assertThat(portrait.title.maxLines).isEqualTo(2)
        assertThat(portrait.subtitle.text).isEqualTo("Aurora")
        assertThat(layout.expanded.landscape.resolveText(values)).isEqualTo(portrait)
    }

    @Test
    fun `a custom template with album placeholder and escape substitutes through the resolved layout`() {
        val nowPlaying = StyleNowPlaying(
            compact = StyleCompactPlayer(
                text = StyleTextBlocks(
                    title = StyleTextBlock(template = "%title%"),
                    subtitle = StyleTextBlock(template = "%artist% · %album% (100%%)"),
                ),
            ),
            expanded = app.omnisonic.core.model.style.OrientationPair(
                portrait = StyleExpandedPlayer(
                    text = StyleTextBlocks(subtitle = StyleTextBlock(template = "%album%")),
                ),
                landscape = StyleExpandedPlayer(),
            ),
        )

        val layout = resolveNowPlayingLayout(nowPlaying)

        assertThat(layout.compact.resolveText(values).subtitle.text)
            .isEqualTo("Aurora · Neon Sky (100%)")
        assertThat(layout.expanded.portrait.resolveText(values).subtitle.text).isEqualTo("Neon Sky")
    }

    @Test
    fun `a missing album value renders empty in the resolved text`() {
        val layout = resolveNowPlayingLayout(StyleNowPlaying())
        val withoutAlbum = values.copy(album = null)

        val compact = layout.compact.resolveText(withoutAlbum)
        assertThat(compact.subtitle.text).isEqualTo("Aurora")

        val custom = resolveNowPlayingLayout(
            StyleNowPlaying(
                compact = StyleCompactPlayer(
                    text = StyleTextBlocks(subtitle = StyleTextBlock(template = "%artist% · %album%")),
                ),
            ),
        ).compact.resolveText(withoutAlbum)
        // P-03: exact empty substitution keeps the dangling separator.
        assertThat(custom.subtitle.text).isEqualTo("Aurora · ")
    }

    @Test
    fun `an empty queue renders every placeholder empty`() {
        val layout = resolveNowPlayingLayout(StyleNowPlaying())

        val empty = layout.expanded.portrait.resolveText(StyleTemplateValues())
        assertThat(empty.title.text).isEqualTo("")
        assertThat(empty.subtitle.text).isEqualTo("")
        assertThat(empty.topBarTitle.text).isEqualTo("")
        assertThat(empty.topBarSubtitle.text).isEqualTo("")
    }
}
