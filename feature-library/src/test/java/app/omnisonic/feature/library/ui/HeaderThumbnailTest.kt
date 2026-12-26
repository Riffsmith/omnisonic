package app.omnisonic.feature.library.ui

import androidx.compose.ui.unit.dp
import app.omnisonic.core.model.style.HeaderThumbnailStyle
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Detail header art geometry for each resolved thumbnail style (UI spec 03). */
class HeaderThumbnailTest {

    @Test
    fun `rounded uses the cover token and square removes the corner`() {
        val rounded = headerThumbnailGeometry(
            HeaderThumbnailStyle.ROUNDED,
            coverCorner = 8.dp,
            artSize = 192.dp,
        )
        val square = headerThumbnailGeometry(
            HeaderThumbnailStyle.SQUARE,
            coverCorner = 8.dp,
            artSize = 192.dp,
        )

        assertThat(rounded).isEqualTo(HeaderThumbnailGeometry(visible = true, cornerRadius = 8.dp))
        assertThat(square).isEqualTo(HeaderThumbnailGeometry(visible = true, cornerRadius = 0.dp))
    }

    @Test
    fun `circle uses half the art size and hidden removes the art area`() {
        val circle = headerThumbnailGeometry(
            HeaderThumbnailStyle.CIRCLE,
            coverCorner = 8.dp,
            artSize = 192.dp,
        )
        val hidden = headerThumbnailGeometry(
            HeaderThumbnailStyle.HIDDEN,
            coverCorner = 8.dp,
            artSize = 192.dp,
        )

        assertThat(circle).isEqualTo(HeaderThumbnailGeometry(visible = true, cornerRadius = 96.dp))
        assertThat(hidden.visible).isFalse()
    }
}
