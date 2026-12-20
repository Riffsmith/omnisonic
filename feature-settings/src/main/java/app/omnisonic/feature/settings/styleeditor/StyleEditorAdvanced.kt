package app.omnisonic.feature.settings.styleeditor

import app.omnisonic.core.model.style.StyleDocument

/**
 * The Advanced view's effective resolved canonical document (D-104, TODO 5f).
 * [text] is exactly the bytes `StyleMutationCoordinator.exportNormalized`
 * writes — the same function TODO 5e's export uses — never a second
 * serialization, a pretty re-format or a reconstruction from tokens. The view is
 * read-only: it never offers raw JSON editing (D-65).
 */
data class StyleEditorAdvancedDocument(
    val styleId: String,
    val styleName: String,
    val schemaVersion: Int = StyleDocument.CURRENT_SCHEMA_VERSION,
    val text: String,
)

/**
 * The Advanced sub-screen's state. [lastImport] is the transient last import
 * report and [lastError] the last typed import/command/export failure, so the
 * screen can say what happened without a second error surface.
 */
data class StyleEditorAdvancedState(
    val document: StyleEditorAdvancedDocument? = null,
    val failure: String? = null,
    val lastImport: String? = null,
    val lastError: String? = null,
)
