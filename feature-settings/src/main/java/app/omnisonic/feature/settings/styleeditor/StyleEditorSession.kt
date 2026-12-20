package app.omnisonic.feature.settings.styleeditor

import app.omnisonic.core.data.style.StyleRevision
import app.omnisonic.core.model.style.StyleDocument
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The route-scoped editor session's Undo stack (D-114 Q4, D-118 Q17, review
 * §3 F-13). One [UndoEntry] per committed write, holding the document exactly
 * as it was before that write; [StyleEditorCommands.undo] replays the inverse
 * through the same 5a0 coordinator, never by a direct repository write.
 *
 * The stack is session-only by construction: it lives in the ViewModel scoped
 * to the outer `styleEditor` back stack entry, so rotation and movement among
 * the editor's sub-screens keep it, while leaving that route (the ViewModel is
 * cleared) and process death (a fresh session) drop it. Nothing is persisted.
 * [record] is called only after a `Saved` result, so failed, stale and refused
 * writes never advance the stack; [clear] is called on the auto-copy switch,
 * a pick, a delete of the active style and an externally observed active
 * change, so Undo never crosses a switch or a delete.
 *
 * The session also owns the D-116 Q6 auto-copy: [recordAutoCopy] maps the
 * built-in id to the fresh copy this session created, so a concurrent or later
 * edit aimed at the built-in continues against the copy instead of creating a
 * second one. [expectOwnedActiveId] marks the active-id change the session
 * itself caused, so the ViewModel's watcher can tell it apart from an external
 * switch and does not drop the just-recorded Undo entry.
 */
class StyleEditorSession {

    /**
     * One committed write's inverse: the document as it was before the command.
     * [requiresOwnership] is true for the editor's active-style writes
     * (`commitEdit`, `reset`, `resetAll`); the list-level [StyleEditorCommands.rename]
     * entry stays false, so an inactive style's rename remains undoable.
     */
    data class UndoEntry(
        val styleId: String,
        val previousDocument: StyleDocument,
        val committedRevision: StyleRevision,
        val requiresOwnership: Boolean = false,
    )

    private val _entries = MutableStateFlow<List<UndoEntry>>(emptyList())

    private val _undoCount = MutableStateFlow(0)

    private val _autoCopies = MutableStateFlow<Map<String, String>>(emptyMap())

    private val _ownedActiveId = MutableStateFlow<String?>(null)

    val entries: StateFlow<List<UndoEntry>> = _entries.asStateFlow()

    val undoCount: StateFlow<Int> = _undoCount.asStateFlow()

    /** Records one committed command; call only after a `Saved` result (D-118 Q17). */
    fun record(entry: UndoEntry) {
        _entries.value = _entries.value + entry
        _undoCount.value = _entries.value.size
    }

    /** The newest entry without removing it, or null when the stack is empty. */
    fun peek(): UndoEntry? = _entries.value.lastOrNull()

    /**
     * Pops the newest entry; call only after its inverse write committed, so a
     * failed or stale undo leaves the stack untouched and retryable.
     */
    fun pop(): UndoEntry? {
        val current = _entries.value
        val last = current.lastOrNull() ?: return null
        _entries.value = current.dropLast(1)
        _undoCount.value = _entries.value.size
        return last
    }

    /**
     * Drops the whole stack: the D-116 Q6 auto-copy switch, a pick, a
     * delete-active and an external active change (D-118 Q17). Leaving the
     * outer editor route drops it too, by the route-scoped ViewModel going away.
     * The auto-copy map and the owned-switch marker go too: after any of these
     * the session no longer owns an active switch.
     */
    fun clear() {
        _entries.value = emptyList()
        _undoCount.value = 0
        _autoCopies.value = emptyMap()
        _ownedActiveId.value = null
    }

    /** Records that [sourceId] (a built-in) was auto-copied to [copyId] by this session. */
    fun recordAutoCopy(sourceId: String, copyId: String) {
        _autoCopies.value = _autoCopies.value + (sourceId to copyId)
    }

    /** The copy this session created for built-in [sourceId], if any. */
    fun autoCopyOf(sourceId: String): String? = _autoCopies.value[sourceId]

    /** Marks [id] as the active id this session itself is switching to. */
    fun expectOwnedActiveId(id: String) {
        _ownedActiveId.value = id
    }

    /**
     * True exactly once when the observed active [id] is the session's own
     * auto-copy switch, so the watcher must not treat it as external.
     */
    fun consumeOwnedActiveId(id: String): Boolean {
        if (_ownedActiveId.value == id) {
            _ownedActiveId.value = null
            return true
        }
        return false
    }
}
