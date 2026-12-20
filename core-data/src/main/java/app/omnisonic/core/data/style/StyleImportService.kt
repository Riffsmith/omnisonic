package app.omnisonic.core.data.style

import android.content.ContentResolver
import android.net.Uri
import app.omnisonic.core.model.style.StyleDecodeResult
import app.omnisonic.core.model.style.StyleDecoder
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleIssue
import app.omnisonic.core.model.style.StyleMigrationResult
import app.omnisonic.core.model.style.StyleMigrator
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.Moshi
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One untrusted style file to read. The service owns the bounds and the encoding. */
fun interface StyleImportSource {

    fun open(): InputStream
}

/** Reads a SAF document previously picked with `ActivityResultContracts.OpenDocument`. */
class SafStyleImportSource(
    private val contentResolver: ContentResolver,
    private val documentUri: Uri,
) : StyleImportSource {

    override fun open(): InputStream =
        contentResolver.openInputStream(documentUri)
            ?: throw IOException("the selected document is not readable")
}

/** Which reader produced the imported document. */
enum class StyleImportOrigin {

    /** Omnisonic's own document form: migrated, then decoded with its warnings. */
    NATIVE,

    /** A third-party export carried over by the import-time converter (D-63). */
    CONVERTED,
}

/**
 * The outcome of one import (`docs/omnisonic/style/style-editor.md`
 * §Import/export, D-83/D-84/D-122 Q18/Q19).
 *
 * [Imported] names the style that was actually saved — its stored id and name,
 * whether D-83 resolved a collision by saving a copy, and whether the document
 * was already committed unchanged — plus the transient warning list. An import
 * never activates: the screen offers an explicit Use action that goes through
 * the ordinary pick path (Q18).
 *
 * [Rejected] is Q19's failure shape: [summary] is the one plain line naming the
 * failure, [issues] is the path-qualified list behind its expandable details.
 * A rejection wrote nothing.
 */
sealed interface StyleImportResult {

    data class Imported(
        val styleId: String,
        val styleName: String,
        val origin: StyleImportOrigin,
        val warnings: List<StyleIssue>,
        val savedAsCopy: Boolean,
        val unchanged: Boolean,
        val derivationRecorded: Boolean = true,
    ) : StyleImportResult

    data class Rejected(
        val summary: String,
        val issues: List<StyleIssue> = emptyList(),
    ) : StyleImportResult
}

/**
 * The one import pipeline (TODO 5e, F-17/D-83/D-84):
 *
 * 1. read the source with a hard size bound, off the calling thread;
 * 2. decode explicitly as UTF-8 — a malformed byte sequence is a rejection, not
 *    the platform reader's silent replacement character;
 * 3. parse once and choose the reader **after** parsing: a root object carrying
 *    `schemaVersion` is a native document, anything else is offered to the
 *    import-time converter. MIME type and file extension are never consulted, so
 *    a mislabelled file cannot pick the wrong path;
 * 4. native: `StyleMigrator` → `StyleDecoder` (keeping its warnings);
 *    converted: `StyleConverter`, which already round-trips its output through
 *    the writer and decoder;
 * 5. hand the document to the 5a0 coordinator's `importWrite`, whose single
 *    canonical write is the only write this pipeline performs; it applies D-83
 *    inside the one mutation lock and never activates.
 *
 * No second parser, validator or write path is introduced: the native path uses
 * exactly the repository's read pipeline, and the only writer is `StyleWriter`.
 */
class StyleImportService(
    private val coordinator: StyleMutationCoordinator,
    private val defaultStyleId: String,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val migrator: StyleMigrator = StyleMigrator(),
) {

    private val treeAdapter: JsonAdapter<Any> = Moshi.Builder().build().adapter(Any::class.java)

    /** Reads, validates and saves one untrusted file; [derivationBaseId] must be a built-in. */
    suspend fun import(
        source: StyleImportSource,
        derivationBaseId: String = defaultStyleId,
    ): StyleImportResult = withContext(ioDispatcher) {
        val bytes = try {
            source.open().use(::readBounded)
        } catch (failure: IOException) {
            return@withContext StyleImportResult.Rejected(
                "The selected file could not be read.",
                listOf(StyleIssue(ROOT, failure.message ?: "the file is not readable")),
            )
        } catch (failure: SecurityException) {
            return@withContext StyleImportResult.Rejected(
                "The selected file could not be read.",
                listOf(StyleIssue(ROOT, failure.message ?: "the file is not readable")),
            )
        }
        if (bytes == null) TOO_LARGE else importBytes(bytes, derivationBaseId)
    }

    /**
     * The same pipeline over bytes already in memory (support and tests). The
     * size bound still applies, so no entry point can bypass it.
     */
    suspend fun importBytes(
        bytes: ByteArray,
        derivationBaseId: String = defaultStyleId,
    ): StyleImportResult = withContext(ioDispatcher) {
        if (bytes.size > MAX_IMPORT_BYTES) return@withContext TOO_LARGE
        val text = decodeUtf8(bytes)
            ?: return@withContext StyleImportResult.Rejected(
                "This file is not valid UTF-8 text, so it was not read.",
            )
        importParsedText(text, derivationBaseId)
    }

    /** Text entry point for support and tests; the size bound still applies. */
    suspend fun importText(
        text: String,
        derivationBaseId: String = defaultStyleId,
    ): StyleImportResult = withContext(ioDispatcher) {
        if (text.toByteArray(Charsets.UTF_8).size > MAX_IMPORT_BYTES) {
            return@withContext TOO_LARGE
        }
        importParsedText(text, derivationBaseId)
    }

    private suspend fun importParsedText(text: String, derivationBaseId: String): StyleImportResult {
        val root = try {
            treeAdapter.fromJson(text)
        } catch (failure: IOException) {
            return rejection("This file is not valid JSON.", ROOT, malformedJson(failure))
        } catch (failure: JsonDataException) {
            return rejection("This file is not valid JSON.", ROOT, malformedJson(failure))
        }
        if (root !is Map<*, *>) {
            return StyleImportResult.Rejected(
                "This file does not contain a style document.",
                listOf(StyleIssue(ROOT, "expected a JSON object")),
            )
        }
        // F-17: the reader is chosen by a schemaVersion sniff **after** parsing.
        // A file claiming a version is a native document even when it is a
        // future or malformed one, so its version error is the one reported.
        return if (root.containsKey("schemaVersion")) {
            importNative(text, derivationBaseId)
        } else {
            importConverted(text, derivationBaseId)
        }
    }

    private suspend fun importNative(text: String, derivationBaseId: String): StyleImportResult {
        val migrated = when (val outcome = migrator.migrate(text)) {
            is StyleMigrationResult.Failed -> return StyleImportResult.Rejected(
                "This style uses a version Omnisonic cannot read: ${outcome.firstMessage}",
                outcome.errors,
            )

            is StyleMigrationResult.Migrated -> outcome.text
        }
        val decoded = when (val outcome = StyleDecoder.decode(migrated)) {
            is StyleDecodeResult.Rejected -> return StyleImportResult.Rejected(
                "This style document is not valid: ${outcome.firstMessage}",
                outcome.errors,
            )

            is StyleDecodeResult.Decoded -> outcome
        }
        return commit(
            document = decoded.document,
            origin = StyleImportOrigin.NATIVE,
            warnings = decoded.warnings,
            derivationBaseId = derivationBaseId,
        )
    }

    private suspend fun importConverted(text: String, derivationBaseId: String): StyleImportResult {
        val converted = when (val outcome = StyleConverter.convert(text)) {
            is StyleConversionResult.Rejected -> return StyleImportResult.Rejected(
                "This file could not be converted into a style: ${outcome.firstMessage}",
                outcome.errors,
            )

            is StyleConversionResult.Converted -> outcome
        }
        return commit(
            document = converted.document,
            origin = StyleImportOrigin.CONVERTED,
            warnings = converted.warnings,
            derivationBaseId = derivationBaseId,
        )
    }

    /**
     * D-83 collision resolution and the one write, both inside the coordinator's
     * lock. The canonical text is produced only by `importWrite`, so this
     * pipeline performs no separate write of its own.
     */
    private suspend fun commit(
        document: StyleDocument,
        origin: StyleImportOrigin,
        warnings: List<StyleIssue>,
        derivationBaseId: String,
    ): StyleImportResult {
        return when (val result = coordinator.importWrite(document, derivationBaseId)) {
            is StyleMutationResult.Saved -> StyleImportResult.Imported(
                styleId = result.id,
                styleName = result.document.name,
                origin = origin,
                warnings = warnings,
                savedAsCopy = result.savedAsCopy,
                unchanged = result.unchanged,
            )

            is StyleMutationResult.Partial -> {
                val committed = result.committed
                if (committed == null) {
                    rejection(summary = "This style could not be saved: ${result.detail}")
                } else {
                    StyleImportResult.Imported(
                        styleId = committed.id,
                        styleName = committed.name,
                        origin = origin,
                        warnings = warnings,
                        savedAsCopy = committed.id != document.id,
                        unchanged = false,
                        derivationRecorded = false,
                    )
                }
            }

            is StyleMutationResult.Rejected -> rejection(
                summary = "This style could not be saved: ${result.firstMessage}",
                issues = result.errors,
            )

            is StyleMutationResult.Failed -> rejection(
                summary = "This style could not be saved: ${result.detail}",
            )

            is StyleMutationResult.NotFound,
            is StyleMutationResult.StaleStyle,
            is StyleMutationResult.Deleted,
            is StyleMutationResult.Switched,
            -> rejection(summary = "This style could not be saved.")
        }
    }

    private fun rejection(
        summary: String,
        path: String = "",
        detail: String? = null,
        issues: List<StyleIssue> = emptyList(),
    ): StyleImportResult.Rejected = StyleImportResult.Rejected(
        summary = summary,
        issues = if (issues.isNotEmpty() || detail == null) {
            issues
        } else {
            listOf(StyleIssue(path.ifEmpty { ROOT }, detail))
        },
    )

    /** Reads at most [MAX_IMPORT_BYTES]; `null` means the source is larger. */
    private fun readBounded(input: InputStream): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(CHUNK_BYTES)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_IMPORT_BYTES) return null
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    /**
     * Strict UTF-8. `StyleRepository.readText` and `File.readText` replace a
     * malformed sequence with U+FFFD, which would let a foreign file reach the
     * converter as silently altered text (F-17); an import must report it.
     */
    private fun malformedJson(failure: Exception): String =
        "malformed JSON: ${failure.message ?: "unreadable document"}"

    private fun decodeUtf8(bytes: ByteArray): String? {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (failure: CharacterCodingException) {
            null
        }
    }

    companion object {

        /** The hard import bound: a shared style file is never trusted to be small. */
        const val MAX_IMPORT_BYTES: Int = 2 * 1024 * 1024

        private const val CHUNK_BYTES = 8 * 1024
        private const val ROOT = "\$"

        private val TOO_LARGE = StyleImportResult.Rejected(
            "This file is larger than 2 MiB, so it was not read.",
        )
    }
}
