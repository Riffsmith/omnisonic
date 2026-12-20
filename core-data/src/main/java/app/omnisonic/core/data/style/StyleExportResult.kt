package app.omnisonic.core.data.style

import app.omnisonic.core.model.style.StyleIssue

/**
 * The normalized export of one style (`docs/omnisonic/style/style-editor.md`
 * §Import/export, TODO 5e). [Exported.text] is the same canonical text
 * `StyleRepository.write` stores — `StyleWriter` output, so an export → import →
 * export round trip is byte-equal and unknown keys cannot leave the app.
 *
 * Only [Exported] carries text: a damaged user file is a [Rejected] here (the
 * raw support export is `StyleMutationCoordinator.exportRaw`), so an export can
 * never hand the user a partial or unvalidated document as their style.
 */
sealed interface StyleExportResult {

    val id: String

    data class Exported(
        override val id: String,
        val name: String,
        val text: String,
    ) : StyleExportResult {

        /** The SAF/share file name: the style id is already a safe path segment. */
        val fileName: String get() = id + StyleRepository.FILE_SUFFIX
    }

    data class Rejected(
        override val id: String,
        val errors: List<StyleIssue>,
    ) : StyleExportResult {
        val firstMessage: String get() = errors.first().message
    }

    data class NotFound(override val id: String) : StyleExportResult

    data class Unreadable(override val id: String, val detail: String) : StyleExportResult

    data class InvalidId(override val id: String) : StyleExportResult
}
