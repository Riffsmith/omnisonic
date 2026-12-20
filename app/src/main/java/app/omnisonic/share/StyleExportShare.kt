package app.omnisonic.share

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * The style share sheet (D-122 Q20): `ACTION_SEND` with `application/json` and
 * an `EXTRA_STREAM` content URI. The bytes are published to
 * [StyleExportProvider] in memory, so no file is written anywhere — the only
 * persistent export target is the SAF `CreateDocument` the user picks.
 */
object StyleExportShare {

    const val MIME_TYPE: String = "application/json"

    const val AUTHORITY_SUFFIX: String = ".styleexport"

    /**
     * Builds the chooser around one export. [token] only addresses this share's
     * bytes; it is never derived from a path the user supplied.
     */
    fun intent(
        context: Context,
        styleId: String,
        fileName: String,
        text: String,
    ): Intent {
        val token = "$styleId-${System.nanoTime().toString(36)}"
        StyleExportPayloads.publish(token, text.toByteArray(Charsets.UTF_8))
        val uri = Uri.Builder()
            .scheme("content")
            .authority(context.packageName + AUTHORITY_SUFFIX)
            .appendPath("style")
            .appendPath(token)
            .build()
        val send = Intent(Intent.ACTION_SEND)
            .setType(MIME_TYPE)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TITLE, fileName)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, null)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
