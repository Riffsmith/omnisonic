package app.omnisonic.style

import androidx.compose.runtime.Immutable
import app.omnisonic.core.model.style.StyleTemplate
import app.omnisonic.core.model.style.StyleTemplateValues
import app.omnisonic.core.model.style.StyleTextBlock
import app.omnisonic.core.model.style.TextAlignment

/**
 * TODO 8b: resolved text values on top of the 8a resolved layout. A renderer
 * substitutes the resolved values through the one pure
 * [StyleTemplate.substitute] function; a missing value renders empty, so no
 * value is invented at render time (`docs/omnisonic/style/style-nowplaying.md`
 * §Templates).
 */
@Immutable
data class ResolvedTextBlock(
    val text: String,
    val alignment: TextAlignment,
    val maxLines: Int,
)

/** The substituted title/subtitle of the block text and of the fixed top bar. */
@Immutable
data class ResolvedPlayerText(
    val title: ResolvedTextBlock,
    val subtitle: ResolvedTextBlock,
    val topBarTitle: ResolvedTextBlock,
    val topBarSubtitle: ResolvedTextBlock,
)

private fun StyleTextBlock.resolve(values: StyleTemplateValues): ResolvedTextBlock =
    ResolvedTextBlock(
        text = StyleTemplate.substitute(template, values),
        alignment = alignment,
        maxLines = maxLines,
    )

/** Substitutes [values] into one resolved player's `text` and `topBar.text`. */
fun ResolvedNowPlayingPlayer.resolveText(values: StyleTemplateValues): ResolvedPlayerText =
    ResolvedPlayerText(
        title = text.title.resolve(values),
        subtitle = text.subtitle.resolve(values),
        topBarTitle = topBar.text.title.resolve(values),
        topBarSubtitle = topBar.text.subtitle.resolve(values),
    )
