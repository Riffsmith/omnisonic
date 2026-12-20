package app.omnisonic.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The style share sheet (D-122 Q20): `ACTION_SEND` with `application/json` and
 * an `EXTRA_STREAM` content URI, served from memory so no file is written
 * except through the user's own SAF picker.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StyleExportShareTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun shareIntentIsAChooserWithAJsonStreamAndReadGrant() {
        val chooser = StyleExportShare.intent(
            context = context,
            styleId = "mine",
            fileName = "mine.json",
            text = "{\"id\":\"mine\"}\n",
        )

        assertThat(chooser.action).isEqualTo(Intent.ACTION_CHOOSER)
        assertThat(chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .isEqualTo(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra(Intent.EXTRA_INTENT) as Intent?
        assertThat(send).isNotNull()
        assertThat(send!!.action).isEqualTo(Intent.ACTION_SEND)
        assertThat(send.type).isEqualTo(StyleExportShare.MIME_TYPE)
        assertThat(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .isEqualTo(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra(Intent.EXTRA_STREAM) as Uri?
        assertThat(uri).isNotNull()
        assertThat(uri!!.scheme).isEqualTo("content")
        assertThat(uri.authority).isEqualTo(context.packageName + StyleExportShare.AUTHORITY_SUFFIX)
    }

    @Test
    fun thePublishedBytesAreReadableThroughTheProvider() {
        val text = "{\n  \"id\": \"mine\"\n}\n"
        val chooser = StyleExportShare.intent(context, "mine", "mine.json", text)
        @Suppress("DEPRECATION")
        val send = requireNotNull(chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
        @Suppress("DEPRECATION")
        val uri = requireNotNull(send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))

        val read = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }

        assertThat(read.toString(Charsets.UTF_8)).isEqualTo(text)
    }
}
