package app.omnisonic.feature.settings.styleeditor

import android.net.Uri

/**
 * The transient import report (D-84, Q19/D-122). It exists for this editor
 * session only: nothing about a conversion is persisted with the style, and
 * the list holds path-qualified messages instead of any settings count.
 *
 * [converted] distinguishes the converter's warnings ("N conversion warnings",
 * the approved D-84 copy) from a native document's decoder warnings
 * ("N unrecognized keys dropped"), so the screen never states a count it cannot
 * prove.
 */
data class StyleEditorImportReport(
    val styleId: String,
    val styleName: String,
    val converted: Boolean,
    val savedAsCopy: Boolean,
    val unchanged: Boolean,
    val derivationRecorded: Boolean,
    val warnings: List<String>,
)

/** Q19's failure shape: one plain line plus the path-qualified details behind it. */
data class StyleEditorImportFailure(
    val summary: String,
    val messages: List<String>,
)

/**
 * The normalized export of the active style while the user saves or shares it.
 * It carries `StyleWriter` output only, so what leaves the app is the same
 * canonical document the store would write (TODO 5e).
 */
data class StyleEditorExport(
    val styleId: String,
    val styleName: String,
    val fileName: String,
    val text: String,
)

/** The Import/export area's state (TODO 5e). */
data class StyleEditorImportExportState(
    val activeStyleId: String? = null,
    val activeStyleName: String? = null,
    val importing: Boolean = false,
    val exporting: Boolean = false,
    val report: StyleEditorImportReport? = null,
    val failure: StyleEditorImportFailure? = null,
    val useFailure: String? = null,
    val exportMessage: String? = null,
    val exportFailure: String? = null,
) {

    /** The suggested SAF file name for the active style. */
    val exportFileName: String? get() = activeStyleId?.let { "$it.json" }
}

/**
 * The callbacks the area hands to `:app`: the two SAF targets report the picked
 * or created document, and Share hands the prepared export out so the host owns
 * the `ACTION_SEND` intent (Q20).
 */
data class StyleEditorImportExportCallbacks(
    val onImportDocument: (Uri) -> Unit = {},
    val onSaveDocument: (Uri) -> Unit = {},
    val onShare: () -> Unit = {},
    val onUseImported: () -> Unit = {},
    val onDismissReport: () -> Unit = {},
    val onDismissFailure: () -> Unit = {},
    val onDismissExport: () -> Unit = {},
)
