package app.omnisonic.feature.library.ui

import androidx.compose.ui.unit.Dp
import app.omnisonic.core.model.style.HeaderThumbnailStyle

/**
 * Geometry of the detail header art area for the resolved header thumbnail
 * style. `ROUNDED` uses the cover shape token, `SQUARE` removes the corner,
 * `CIRCLE` rounds the square art into a circle, and `HIDDEN` removes the art
 * area and its spacer.
 */
internal data class HeaderThumbnailGeometry(
    val visible: Boolean,
    val cornerRadius: Dp,
)

internal fun headerThumbnailGeometry(
    style: HeaderThumbnailStyle,
    coverCorner: Dp,
    artSize: Dp,
): HeaderThumbnailGeometry = when (style) {
    HeaderThumbnailStyle.SQUARE -> HeaderThumbnailGeometry(visible = true, cornerRadius = Dp(0f))
    HeaderThumbnailStyle.ROUNDED -> HeaderThumbnailGeometry(visible = true, cornerRadius = coverCorner)
    HeaderThumbnailStyle.CIRCLE -> HeaderThumbnailGeometry(visible = true, cornerRadius = artSize / 2)
    HeaderThumbnailStyle.HIDDEN -> HeaderThumbnailGeometry(visible = false, cornerRadius = Dp(0f))
}
