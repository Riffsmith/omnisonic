package app.omnisonic.style

import androidx.compose.ui.text.font.FontFamily
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleFontFamilies
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

/**
 * The D-87 platform font catalog and its deterministic role partition (F-10):
 * title → display/headline/title, body → body/caption, nav → label, with the
 * platform default for a null or unknown ref and nothing else in the typography
 * ramp changing (`docs/omnisonic/style/style-editor.md` §9).
 */
class StyleFontCatalogTest {

    private val base = DefaultStyleTokens.typography

    private fun fonts(
        title: String? = null,
        body: String? = null,
        nav: String? = null,
    ): FontTokens = FontTokens(fontFamilies = FontFamilies(title = title, body = body, nav = nav))

    private fun TypeToken.withoutFamily(): List<Any> = listOf(size, lineHeight, weight, letterSpacing)

    private fun TypographyTokens.slots(): List<TypeToken> = listOf(
        displayLarge, displayMedium, displaySmall,
        headlineLarge, headlineMedium, headlineSmall,
        titleLarge, titleMedium, titleSmall,
        bodyLarge, bodyMedium, bodySmall,
        labelLarge, labelMedium, labelSmall,
        caption,
    )

    @Test
    fun `the recorded catalog order maps each role group to its own family`() {
        assertThat(StyleFontFamily.entries.map { it.ref })
            .containsExactly(null, "sans-serif", "serif", "monospace")
            .inOrder()
        assertThat(StyleFontFamily.entries.map { it.family }).containsExactly(
            null,
            FontFamily.SansSerif,
            FontFamily.Serif,
            FontFamily.Monospace,
        ).inOrder()

        val styled = base.withFamilies(fonts(title = "serif", body = "sans-serif", nav = "monospace"))

        val title = listOf(
            styled.displayLarge, styled.displayMedium, styled.displaySmall,
            styled.headlineLarge, styled.headlineMedium, styled.headlineSmall,
            styled.titleLarge, styled.titleMedium, styled.titleSmall,
        )
        val body = listOf(
            styled.bodyLarge, styled.bodyMedium, styled.bodySmall, styled.caption,
        )
        val nav = listOf(styled.labelLarge, styled.labelMedium, styled.labelSmall)

        assertThat(title.map { it.toTextStyle().fontFamily })
            .containsExactlyElementsIn(List(title.size) { FontFamily.Serif })
        assertThat(body.map { it.toTextStyle().fontFamily })
            .containsExactlyElementsIn(List(body.size) { FontFamily.SansSerif })
        assertThat(nav.map { it.toTextStyle().fontFamily })
            .containsExactlyElementsIn(List(nav.size) { FontFamily.Monospace })

        val typography = base.toTypography(fonts(title = "serif", body = "sans-serif", nav = "monospace"))
        assertThat(typography.displayLarge.fontFamily).isEqualTo(FontFamily.Serif)
        assertThat(typography.headlineSmall.fontFamily).isEqualTo(FontFamily.Serif)
        assertThat(typography.titleSmall.fontFamily).isEqualTo(FontFamily.Serif)
        assertThat(typography.bodySmall.fontFamily).isEqualTo(FontFamily.SansSerif)
        assertThat(typography.labelLarge.fontFamily).isEqualTo(FontFamily.Monospace)
        assertThat(typography.labelSmall.fontFamily).isEqualTo(FontFamily.Monospace)
    }

    @Test
    fun `system default keeps every slot on the platform default`() {
        val styled = base.withFamilies(FontTokens())

        assertThat(styled.slots().map { it.toTextStyle().fontFamily }).containsExactlyElementsIn(
            List<FontFamily?>(styled.slots().size) { null },
        )
        assertThat(styled).isEqualTo(base)
        assertThat(StyleFontFamily.familyFor(null)).isNull()
    }

    @Test
    fun `an unknown family resolves to the platform default and changes no other token`() {
        val unknown = fonts(title = "Title Face", body = "Sans Serif", nav = "")

        val styled = base.withFamilies(unknown)

        assertThat(StyleFontFamily.fromRef("Title Face")).isEqualTo(StyleFontFamily.SYSTEM_DEFAULT)
        assertThat(styled.slots().map { it.toTextStyle().fontFamily }).containsExactlyElementsIn(
            List<FontFamily?>(styled.slots().size) { null },
        )
        assertThat(styled).isEqualTo(base)
        assertThat(styled.slots().map { it.withoutFamily() })
            .isEqualTo(base.slots().map { it.withoutFamily() })

        val again = base.withFamilies(unknown)
        assertThat(again).isEqualTo(styled)
    }

    @Test
    fun `the resolver carries the document families into its typography`() {
        val document = StyleDocument(id = "builtin-default", name = "Default").let { plain ->
            plain.copy(
                app = plain.app.copy(
                    fontFamilies = StyleFontFamilies(
                        title = "monospace",
                        body = "serif",
                        nav = "sans-serif",
                    ),
                ),
            )
        }

        val tokens = StyleTokenResolver.resolve(document)

        assertThat(tokens.typography.titleLarge.fontFamily).isEqualTo(FontFamily.Monospace)
        assertThat(tokens.typography.caption.fontFamily).isEqualTo(FontFamily.Serif)
        assertThat(tokens.typography.labelSmall.fontFamily).isEqualTo(FontFamily.SansSerif)
        assertThat(tokens.typography.toTypography(tokens.fonts).titleMedium.fontFamily)
            .isEqualTo(FontFamily.Monospace)
    }
}
