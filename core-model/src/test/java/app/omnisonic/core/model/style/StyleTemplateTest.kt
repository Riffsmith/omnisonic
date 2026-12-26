package app.omnisonic.core.model.style

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * TODO 8b: the exact template grammar — `%title%`/`%artist%`/`%album%`
 * placeholders, `%%` literal escape, unknown/unterminated rejection with the
 * template's path, length bound — and the one pure substitution function over
 * resolved values (missing value renders empty, never invented).
 */
class StyleTemplateTest {

    private fun document(nowPlaying: String): String =
        """{"schemaVersion":4,"id":"style-id","name":"Style name","app":{},"home":{},"pages":{},"nowPlaying":$nowPlaying,"navigation":{}}"""

    private fun rejected(json: String): StyleDecodeResult.Rejected =
        when (val result = StyleDecoder.decode(json)) {
            is StyleDecodeResult.Rejected -> result
            is StyleDecodeResult.Decoded -> throw AssertionError("expected a rejection, got ${result.document}")
        }

    private fun accepted(json: String): StyleDecodeResult.Decoded =
        when (val result = StyleDecoder.decode(json)) {
            is StyleDecodeResult.Decoded -> result
            is StyleDecodeResult.Rejected ->
                throw AssertionError("expected a decoded document, got ${result.errors.map { it.message }}")
        }

    private fun written(document: StyleDocument): String =
        when (val result = StyleWriter.write(document)) {
            is StyleWriteResult.Written -> result.text
            is StyleWriteResult.Failed -> throw AssertionError("expected text, got ${result.errors.map { it.message }}")
        }

    private val values = StyleTemplateValues(title = "Night Ride", artist = "Aurora", album = "Neon Sky")

    @Test
    fun `substitution resolves every placeholder`() {
        assertThat(StyleTemplate.substitute("%title%", values)).isEqualTo("Night Ride")
        assertThat(StyleTemplate.substitute("%artist%", values)).isEqualTo("Aurora")
        assertThat(StyleTemplate.substitute("%album%", values)).isEqualTo("Neon Sky")
    }

    @Test
    fun `a combined template substitutes placeholders and keeps literal text verbatim`() {
        assertThat(StyleTemplate.substitute("%artist% · %album% — %title%", values))
            .isEqualTo("Aurora · Neon Sky — Night Ride")
        assertThat(StyleTemplate.substitute("", values)).isEqualTo("")
        assertThat(StyleTemplate.substitute("no placeholders", values)).isEqualTo("no placeholders")
    }

    @Test
    fun `a doubled percent is a literal percent`() {
        assertThat(StyleTemplate.substitute("100%%", values)).isEqualTo("100%")
        assertThat(StyleTemplate.substitute("%%title%%", values)).isEqualTo("%title%")
        assertThat(StyleTemplate.substitute("%%%album%%%", values)).isEqualTo("%Neon Sky%")
    }

    @Test
    fun `a missing value renders empty and never invents one`() {
        val empty = StyleTemplateValues()
        assertThat(StyleTemplate.substitute("%title%/%artist%/%album%", empty)).isEqualTo("//")
        // P-03: exact empty substitution keeps the dangling separator; no polish here.
        assertThat(StyleTemplate.substitute("%artist% · %album%", StyleTemplateValues(artist = "Aurora")))
            .isEqualTo("Aurora · ")
    }

    @Test
    fun `substitution is total on an invalid template and renders its raw characters`() {
        assertThat(StyleTemplate.substitute("%genre%", values)).isEqualTo("%genre%")
        assertThat(StyleTemplate.substitute("%title", values)).isEqualTo("%title")
    }

    @Test
    fun `an unknown placeholder rejects at decode with the template path`() {
        val rejected = rejected(
            document("""{"compact":{"text":{"title":{"template":"%genre%"}}}}"""),
        )

        assertThat(rejected.errors).hasSize(1)
        assertThat(rejected.firstMessage).isEqualTo(
            "nowPlaying.compact.text.title.template: unknown placeholder '%genre%'; " +
                "expected one of %title%, %artist%, %album%",
        )
    }

    @Test
    fun `an unterminated placeholder rejects at decode with the template path`() {
        val rejected = rejected(
            document("""{"compact":{"text":{"subtitle":{"template":"%artist% · %"}}}}"""),
        )

        assertThat(rejected.errors).hasSize(1)
        assertThat(rejected.firstMessage).isEqualTo(
            "nowPlaying.compact.text.subtitle.template: " +
                "unterminated placeholder: the '%' at position 11 has no closing '%'",
        )
    }

    @Test
    fun `a top bar template rejects at its own path`() {
        val rejected = rejected(
            document(
                """{"expanded":{"portrait":{"topBar":{"text":{"subtitle":{"template":"%track%"}}}},"landscape":{}}}""",
            ),
        )

        assertThat(rejected.errors).hasSize(1)
        assertThat(rejected.firstMessage).isEqualTo(
            "nowPlaying.expanded.portrait.topBar.text.subtitle.template: " +
                "unknown placeholder '%track%'; expected one of %title%, %artist%, %album%",
        )
    }

    @Test
    fun `a template over the length bound rejects and one at the bound decodes`() {
        val tooLong = rejected(
            document("""{"compact":{"text":{"title":{"template":"${"a".repeat(257)}"}}}}"""),
        )
        assertThat(tooLong.errors).hasSize(1)
        assertThat(tooLong.firstMessage).isEqualTo(
            "nowPlaying.compact.text.title.template: template length 257 is out of range 0..256",
        )

        val atBound = accepted(
            document("""{"compact":{"text":{"title":{"template":"${"a".repeat(256)}"}}}}"""),
        )
        assertThat(atBound.document.nowPlaying.compact.text.title.template).hasLength(256)
        assertThat(atBound.warnings).isEmpty()
    }

    @Test
    fun `every placeholder and the percent escape decode with zero warnings`() {
        val decoded = accepted(
            document(
                """{"compact":{"text":{"title":{"template":"%title%"},
                    "subtitle":{"template":"%artist% · %album% (100%%)"}}}}""",
            ),
        )

        assertThat(decoded.warnings).isEmpty()
        assertThat(decoded.document.nowPlaying.compact.text.subtitle.template)
            .isEqualTo("%artist% · %album% (100%%)")
    }

    @Test
    fun `templates with escapes and placeholders round-trip through the writer byte-stable`() {
        val document = StyleDocument(id = "tpl", name = "Templates").copy(
            nowPlaying = StyleNowPlaying(
                compact = StyleCompactPlayer(
                    text = StyleTextBlocks(
                        title = StyleTextBlock(template = "%title%"),
                        subtitle = StyleTextBlock(template = "%artist% · %album% (100%%)"),
                    ),
                ),
            ),
        )

        val text = written(document)
        val decoded = accepted(text)

        assertThat(decoded.document).isEqualTo(document)
        assertThat(decoded.warnings).isEmpty()
        assertThat(written(decoded.document)).isEqualTo(text)
        assertThat(text).contains("\"template\": \"%artist% · %album% (100%%)\"")
    }

    @Test
    fun `the writer rejects an invalid template as a whole`() {
        val invalid = StyleDocument(id = "bad", name = "Bad").copy(
            nowPlaying = StyleNowPlaying(
                compact = StyleCompactPlayer(
                    text = StyleTextBlocks(title = StyleTextBlock(template = "%genre%")),
                ),
            ),
        )

        val failed = when (val result = StyleWriter.write(invalid)) {
            is StyleWriteResult.Failed -> result
            is StyleWriteResult.Written -> throw AssertionError("expected a failure, got:\n${result.text}")
        }

        assertThat(failed.firstMessage).isEqualTo(
            "nowPlaying.compact.text.title.template: unknown placeholder '%genre%'; " +
                "expected one of %title%, %artist%, %album%",
        )
    }

    @Test
    fun `insert at caret splices the placeholder token at the clamped position`() {
        assertThat(StyleTemplate.insertPlaceholderAtCaret("%title%", 7, StyleTemplatePlaceholder.ARTIST))
            .isEqualTo("%title%%artist%")
        assertThat(StyleTemplate.insertPlaceholderAtCaret("%title%", 0, StyleTemplatePlaceholder.ALBUM))
            .isEqualTo("%album%%title%")
        assertThat(StyleTemplate.insertPlaceholderAtCaret("ab", 1, StyleTemplatePlaceholder.TITLE))
            .isEqualTo("a%title%b")
        assertThat(StyleTemplate.insertPlaceholderAtCaret("ab", 99, StyleTemplatePlaceholder.TITLE))
            .isEqualTo("ab%title%")
        assertThat(StyleTemplate.insertPlaceholderAtCaret("ab", -3, StyleTemplatePlaceholder.TITLE))
            .isEqualTo("%title%ab")
    }
}
