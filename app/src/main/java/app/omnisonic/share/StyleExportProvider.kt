package app.omnisonic.share

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap

/**
 * The in-memory payloads a style share is reading from. A share must not write
 * a file anywhere the user did not choose (D-122 Q20), so the normalized export
 * lives in this process's memory for the lifetime of the share and is served
 * through [StyleExportProvider]'s pipe. The map keeps a few recent exports so a
 * receiver that opens the URI a moment later still reads the right bytes.
 */
internal object StyleExportPayloads {

    private const val MAX_ENTRIES = 8

    private val payloads = ConcurrentHashMap<String, ByteArray>()

    fun publish(token: String, bytes: ByteArray) {
        if (payloads.size >= MAX_ENTRIES) payloads.clear()
        payloads[token] = bytes
    }

    fun read(token: String): ByteArray? = payloads[token]
}

/**
 * Read-only `content://` source for one shared style export. It exists because
 * `ACTION_SEND` requires `EXTRA_STREAM` to be a content URI while the export
 * must not be written to a cache file; [openFile] streams the in-memory bytes
 * through a pipe, so the receiving app reads exactly the text the editor
 * produced and nothing persists afterwards.
 */
class StyleExportProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = StyleExportShare.MIME_TYPE

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("style exports are read-only")
        val token = uri.lastPathSegment ?: throw FileNotFoundException("missing style export")
        val bytes = StyleExportPayloads.read(token)
            ?: throw FileNotFoundException("the style export is no longer available")
        val pipe = ParcelFileDescriptor.createPipe()
        val read = pipe[0]
        val write = pipe[1]
        Thread(
            {
                ParcelFileDescriptor.AutoCloseOutputStream(write).use { output ->
                    output.write(bytes)
                    output.flush()
                }
            },
            "style-export-stream",
        ).start()
        return read
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("style exports are read-only")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("style exports are read-only")

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = throw UnsupportedOperationException("style exports are read-only")
}
