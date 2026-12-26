package app.omnisonic.core.model.style

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * TODO 7a: the `home` list is the ordered, hideable Home composition. A section
 * kind is the stable key of the resolved layout, so a duplicate rejects with
 * its indexed path (F-19, the D-64/D-68 contract) instead of reaching
 * composition as two equal keys; order and visibility are the stored list
 * itself, so a write and a re-decode round-trip them unchanged.
 */
class StyleHomeCompositionTest {

    @Test
    fun `a duplicate home section rejects with its indexed path`() {
        val rejected = decodeHome(
            """[{"section":"FAVORITES"},{"section":"FAVORITES","visible":false}]""",
        ) as StyleDecodeResult.Rejected

        val duplicate = rejected.errors.single { "duplicate home section" in it.message }
        assertThat(duplicate.path).isEqualTo("home.sections[1]")
        assertThat(duplicate.message).contains("FAVORITES")
        assertThat(duplicate.message).contains("first at [0]")
    }

    @Test
    fun `an unknown home section rejects with its own indexed path`() {
        val rejected = decodeHome(
            """[{"section":"FAVORITES"},{"section":"TRENDING"}]""",
        ) as StyleDecodeResult.Rejected

        val unknown = rejected.errors.single { it.path == "home.sections[1].section" }
        assertThat(unknown.message).contains("TRENDING")
    }

    @Test
    fun `the default document resolves the four real home sections in order`() {
        val decoded = StyleDecoder.decode(document(home = "{}")) as StyleDecodeResult.Decoded

        assertThat(decoded.document.home.sections).containsExactly(
            HomeSectionEntry(HomeSection.RECENTLY_PLAYED),
            HomeSectionEntry(HomeSection.RECENTLY_ADDED),
            HomeSectionEntry(HomeSection.MOST_PLAYED),
            HomeSectionEntry(HomeSection.FAVORITES),
        ).inOrder()
    }

    @Test
    fun `reordered and hidden sections survive a write and a re-decode`() {
        val document = StyleDocument(
            id = "home-order",
            name = "Home order",
            home = StyleHome(
                sections = listOf(
                    HomeSectionEntry(HomeSection.FAVORITES),
                    HomeSectionEntry(HomeSection.RECENTLY_ADDED, visible = false),
                    HomeSectionEntry(HomeSection.MOST_PLAYED),
                    HomeSectionEntry(HomeSection.RECENTLY_PLAYED),
                ),
            ),
        )

        val written = StyleWriter.write(document) as StyleWriteResult.Written
        val decoded = StyleDecoder.decode(written.text) as StyleDecodeResult.Decoded

        assertThat(decoded.document.home).isEqualTo(document.home)
        assertThat(decoded.document.home.sections.map { it.section }).containsExactly(
            HomeSection.FAVORITES,
            HomeSection.RECENTLY_ADDED,
            HomeSection.MOST_PLAYED,
            HomeSection.RECENTLY_PLAYED,
        ).inOrder()
        assertThat(decoded.document.home.sections.map { it.visible })
            .containsExactly(true, false, true, true).inOrder()
    }

    @Test
    fun `a duplicate section cannot be written`() {
        val document = StyleDocument(
            id = "home-duplicate",
            name = "Home duplicate",
            home = StyleHome(
                sections = listOf(
                    HomeSectionEntry(HomeSection.FAVORITES),
                    HomeSectionEntry(HomeSection.FAVORITES),
                ),
            ),
        )

        val written = StyleWriter.write(document)

        assertThat(written).isInstanceOf(StyleWriteResult.Failed::class.java)
        val errors = (written as StyleWriteResult.Failed).errors
        assertThat(errors.any { it.path == "home.sections[1]" }).isTrue()
    }

    private fun decodeHome(sections: String): StyleDecodeResult =
        StyleDecoder.decode(document(home = """{"sections":$sections}"""))

    private fun document(home: String): String = """
        {"schemaVersion":4,"id":"home-style","name":"Home style",
         "app":{},"home":$home,"pages":{},"nowPlaying":{},"navigation":{}}
    """.trimIndent()
}
