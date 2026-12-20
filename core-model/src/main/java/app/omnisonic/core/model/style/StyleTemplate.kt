package app.omnisonic.core.model.style

/**
 * TODO 8b: the placeholder vocabulary of a [StyleTextBlock.template]. Every
 * placeholder has an evidenced value source (`%title%`/`%artist%` from the
 * queue entry, `%album%` through the song→album link, F-21); no other name is
 * representable (`docs/omnisonic/style/style-nowplaying.md` §Templates).
 */
enum class StyleTemplatePlaceholder(val token: String) {
    TITLE("%title%"),
    ARTIST("%artist%"),
    ALBUM("%album%"),
    ;

    companion object {
        private val byName: Map<String, StyleTemplatePlaceholder> =
            entries.associateBy { it.token.removeSurrounding("%") }

        internal fun fromName(name: String): StyleTemplatePlaceholder? = byName[name]

        val tokenList: List<String> = entries.map { it.token }
    }
}

/**
 * The resolved values one substitution pass reads. A null value renders empty —
 * substitution never invents a value (TODO 8b completion criterion).
 */
data class StyleTemplateValues(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
)

/**
 * TODO 8b: the exact template grammar and its one pure substitution function
 * over [StyleTemplateValues]. Pure Kotlin, no Android type, so `:core-model`
 * owns it and `:style`/the editor reuse it.
 *
 * Grammar: literal text interleaved with `%name%` placeholders whose name is
 * in [StyleTemplatePlaceholder]; `%%` is an escaped literal `%`. An unknown
 * name or an unterminated `%` rejects at decode with the template's path
 * (D-68 contract, no warn-and-drop); a missing value renders empty.
 */
object StyleTemplate {

    /**
     * Decoder policy bound on a template string's length in chars. Like the
     * other §5 ranges it may widen in a later child without a schema bump.
     */
    val lengthRange: IntRange = 0..256

    private sealed interface Segment {
        data class Literal(val text: String) : Segment
        data class Placeholder(val name: String) : Segment
        /** Invalid in a decoded document (unknown or unterminated); rendered raw, never as a value. */
        data class Invalid(val raw: String) : Segment
    }

    private fun parse(template: String): List<Segment> {
        val segments = mutableListOf<Segment>()
        val literal = StringBuilder()
        fun flushLiteral() {
            if (literal.isNotEmpty()) {
                segments += Segment.Literal(literal.toString())
                literal.clear()
            }
        }
        var i = 0
        while (i < template.length) {
            if (template[i] != '%') {
                literal.append(template[i])
                i += 1
                continue
            }
            if (i + 1 < template.length && template[i + 1] == '%') {
                literal.append('%')
                i += 2
                continue
            }
            val closing = template.indexOf('%', i + 1)
            if (closing == -1) {
                flushLiteral()
                segments += Segment.Invalid(template.substring(i))
                break
            }
            val name = template.substring(i + 1, closing)
            flushLiteral()
            if (StyleTemplatePlaceholder.fromName(name) == null) {
                segments += Segment.Invalid(template.substring(i, closing + 1))
            } else {
                segments += Segment.Placeholder(name)
            }
            i = closing + 1
        }
        flushLiteral()
        return segments
    }

    /**
     * Decode-time validation of one template string at [path]: length bound,
     * unknown placeholder and unterminated `%` each report one error.
     */
    internal fun validate(path: String, template: String, issues: StyleIssues) {
        if (template.length !in lengthRange) {
            issues.error(
                path,
                "template length ${template.length} is out of range " +
                    "${lengthRange.first}..${lengthRange.last}",
            )
        }
        var i = 0
        while (i < template.length) {
            if (template[i] != '%') {
                i += 1
                continue
            }
            if (i + 1 < template.length && template[i + 1] == '%') {
                i += 2
                continue
            }
            val closing = template.indexOf('%', i + 1)
            if (closing == -1) {
                issues.error(
                    path,
                    "unterminated placeholder: the '%' at position $i has no closing '%'",
                )
                return
            }
            val name = template.substring(i + 1, closing)
            if (StyleTemplatePlaceholder.fromName(name) == null) {
                issues.error(
                    path,
                    "unknown placeholder '%$name%'; expected one of " +
                        StyleTemplatePlaceholder.tokenList.joinToString(", "),
                )
            }
            i = closing + 1
        }
    }

    /**
     * The one pure substitution function: placeholders resolve to their value or
     * empty when missing, `%%` renders a literal `%`, literal text is verbatim.
     * Total over any string; on an invalid segment it renders the raw characters,
     * so no value is ever invented at render time.
     */
    fun substitute(template: String, values: StyleTemplateValues): String {
        val out = StringBuilder(template.length)
        for (segment in parse(template)) {
            when (segment) {
                is Segment.Literal -> out.append(segment.text)
                is Segment.Placeholder -> when (segment.name) {
                    "title" -> out.append(values.title ?: "")
                    "artist" -> out.append(values.artist ?: "")
                    "album" -> out.append(values.album ?: "")
                    else -> Unit
                }
                is Segment.Invalid -> out.append(segment.raw)
            }
        }
        return out.toString()
    }

    /**
     * The editor's insert-at-caret: inserts [placeholder]'s token into
     * [template] at [caret], clamped to `0..template.length`.
     */
    fun insertPlaceholderAtCaret(
        template: String,
        caret: Int,
        placeholder: StyleTemplatePlaceholder,
    ): String {
        val at = caret.coerceIn(0, template.length)
        return template.substring(0, at) + placeholder.token + template.substring(at)
    }
}
