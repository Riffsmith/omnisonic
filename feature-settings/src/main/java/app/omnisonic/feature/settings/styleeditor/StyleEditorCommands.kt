package app.omnisonic.feature.settings.styleeditor

import app.omnisonic.core.data.style.StyleIdGenerator
import app.omnisonic.core.data.style.StyleMergeResult
import app.omnisonic.core.data.style.StyleMerger
import app.omnisonic.core.data.style.StyleMutationCoordinator
import app.omnisonic.core.data.style.StyleMutationResult
import app.omnisonic.core.data.style.StyleOrigin
import app.omnisonic.core.data.style.StyleRawResult
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.data.style.StyleRepository
import app.omnisonic.core.data.style.StyleResetScope
import app.omnisonic.core.data.style.StyleRevision
import app.omnisonic.core.data.style.StyleTextResult
import app.omnisonic.core.data.style.styleRevisionOf
import app.omnisonic.core.model.style.HeaderThumbnailStyle
import app.omnisonic.core.model.style.HomeSection
import app.omnisonic.core.model.style.NowPlayingBlock
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.RowInfoField
import app.omnisonic.core.model.style.StyleControlButton
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleIssue
import app.omnisonic.core.model.style.StyleTemplate
import app.omnisonic.core.model.style.StyleTemplatePlaceholder
import app.omnisonic.core.model.style.StyleTextBlocks
import app.omnisonic.style.LibraryList
import app.omnisonic.style.ResolvedListGeometry
import app.omnisonic.style.columnsFor
import app.omnisonic.style.spacingFor
import app.omnisonic.style.withColumnStep
import app.omnisonic.style.withSpacingStep
import app.omnisonic.style.withSectionMoved
import app.omnisonic.style.withSectionVisibility
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What the editor is editing right now: the style id it opened and the revision
 * it last observed (`docs/omnisonic/style/style-editor.md` §1). The seam never
 * retries a transform against a revision it did not see.
 */
data class StyleEditTarget(
    val id: String,
    val revision: StyleRevision,
)

/**
 * App-generated names for app-created copies (D-116 Q8). Names are unique
 * against the list the caller passes, compared case-insensitively so two styles
 * cannot differ only in letter case. TODO 5b WP03 reuses this for the Styles
 * duplicate command.
 */
class StyleCopyNaming {

    fun nameFor(sourceName: String, taken: Collection<String>): String {
        val stem = sourceName.trim().ifBlank { DEFAULT_STEM }
        val used = taken.map { it.trim().lowercase() }.toSet()
        val first = "$stem copy"
        if (first.lowercase() !in used) return first
        var index = 2
        while ("$stem copy $index".lowercase() in used) {
            index += 1
        }
        return "$stem copy $index"
    }

    private companion object {
        const val DEFAULT_STEM = "Style"
    }
}

/**
 * Which now-playing composition a selected entry belongs to (D-110; the editor
 * rows of TODO 8f2 address one of these).
 */
enum class StyleEditorPlayerSurface { COMPACT, EXPANDED_PORTRAIT, EXPANDED_LANDSCAPE }

/**
 * TODO 8b: which template slot of a player surface an editor insert targets —
 * the block text or the fixed top bar's title/subtitle line.
 */
enum class StyleEditorTextSlot { TEXT_TITLE, TEXT_SUBTITLE, TOP_BAR_TITLE, TOP_BAR_SUBTITLE }

/**
 * D-110 selected-entry reset: one block by its unique [NowPlayingBlockKind] or
 * one button by its validated positional index. Never a whole-list reset, and
 * an entry that cannot be matched exactly is refused, never a silent no-op.
 */
sealed interface StyleEditorSelectedEntry {

    data class Block(val kind: NowPlayingBlockKind) : StyleEditorSelectedEntry

    data class Button(val index: Int) : StyleEditorSelectedEntry
}

/**
 * The committed-edit seam the editor screens call (TODO 5b WP01, consumed by
 * TODO 5c; TODO 5d adds the session Undo). For a user style it issues exactly
 * one [StyleMutationCoordinator.update] and records one session entry when it
 * lands.
 *
 * For a built-in it performs the D-116 Q6 two-stage auto-copy: a pristine
 * fresh-id copy whose D-82 derivation base is the built-in is persisted and
 * activated through one `create`, the prior session history is cleared, and
 * the mutation is then applied as the first undoable `update` on the copy. The
 * built-in asset itself is never written. Results are returned as the
 * coordinator produced them: a copy that was saved but not switched is
 * `Partial` (saved inactive) and no history is recorded for any failure.
 *
 * The two-stage auto-copy is owned by the session: [copyMutex] serializes it
 * end to end — copy creation, the session mapping and the copy's first update —
 * and any concurrent or later edit that still targets the built-in waits for
 * that handoff and is then retargeted to the session's copy at its committed
 * revision. So two simultaneous first edits of one built-in produce exactly one
 * copy holding both fields: never two copies, a lost field or a self-inflicted
 * stale refusal against the revision the first edit just committed.
 */
class StyleEditorCommands(
    private val repository: StyleRepository,
    private val coordinator: StyleMutationCoordinator,
    private val session: StyleEditorSession,
    private val naming: StyleCopyNaming = StyleCopyNaming(),
    private val newId: StyleIdGenerator = StyleIdGenerator.Default,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val copyMutex = Mutex()

    /**
     * The D-116 Q6 handoff is one compound operation: resolving the session's
     * copy, reading its committed revision and issuing the update all happen
     * under [copyMutex]. An edit that already sees this session's mapping must
     * therefore wait for the first edit's copy-and-update sequence rather than
     * reading the pristine copy revision and refusing itself as stale against
     * the revision that sequence just committed.
     */
    suspend fun commitEdit(
        target: StyleEditTarget,
        transform: (StyleDocument) -> StyleDocument,
    ): StyleMutationResult {
        if (session.autoCopyOf(target.id) != null) {
            return copyMutex.withLock { commitEditLocked(target, transform) }
        }
        val loaded = repository.read(target.id) as? StyleReadResult.Loaded
        if (loaded == null || loaded.origin == StyleOrigin.USER) {
            return commitOnUserStyle(target, transform)
        }
        return copyMutex.withLock { commitOnBuiltInLocked(loaded.document, target.revision, transform) }
    }

    /** [commitEdit] dispatch for a target that takes part in the auto-copy handoff. */
    private suspend fun commitEditLocked(
        target: StyleEditTarget,
        transform: (StyleDocument) -> StyleDocument,
    ): StyleMutationResult {
        val resolved = autoCopyTarget(target) ?: target
        val loaded = repository.read(resolved.id) as? StyleReadResult.Loaded
        if (loaded == null || loaded.origin == StyleOrigin.USER) {
            return commitOnUserStyle(resolved, transform)
        }
        return commitOnBuiltInLocked(loaded.document, resolved.revision, transform)
    }

    /**
     * The session's auto-copy target for [target] when [target] names a built-in
     * this session already copied: the copy's id at its currently stored
     * revision, so the edit lands as one ordinary revision-checked `update`.
     * Callers hold [copyMutex], so this never observes a half-finished handoff.
     */
    private fun autoCopyTarget(target: StyleEditTarget): StyleEditTarget? {
        val copyId = session.autoCopyOf(target.id) ?: return null
        val revision = (repository.read(copyId) as? StyleReadResult.Loaded)
            ?.document
            ?.let(::styleRevisionOf)
            ?: return null
        return StyleEditTarget(copyId, revision)
    }

    private suspend fun commitOnUserStyle(
        target: StyleEditTarget,
        transform: (StyleDocument) -> StyleDocument,
    ): StyleMutationResult {
        val before = beforeDocument(target)
        val result = coordinator.update(target.id, target.revision, transform)
        if (result is StyleMutationResult.Saved && before != null) {
            session.record(
                StyleEditorSession.UndoEntry(
                    target.id,
                    before,
                    result.revision,
                    requiresOwnership = true,
                ),
            )
        }
        return result
    }

    /**
     * Creates and activates the pristine copy, records the session mapping, then
     * applies the mutation as the copy's first update — all while [copyMutex] is
     * held, so no other edit of this session can observe the mapping before the
     * copy's first revision exists. Callers hold [copyMutex]; it is not
     * reentrant and must not be taken again here.
     */
    private suspend fun commitOnBuiltInLocked(
        source: StyleDocument,
        expectedRevision: StyleRevision,
        transform: (StyleDocument) -> StyleDocument,
    ): StyleMutationResult {
        // Another command of this session may already have auto-copied this
        // built-in; continue against that copy instead of creating a second one.
        autoCopyTarget(StyleEditTarget(source.id, expectedRevision))
            ?.let { return commitOnUserStyle(it, transform) }
        val revision = styleRevisionOf(source)
            ?: return StyleMutationResult.Failed(
                source.id,
                "the built-in style cannot be normalized; nothing was written",
            )
        if (revision != expectedRevision) {
            return StyleMutationResult.StaleStyle(source.id, expectedRevision, revision)
        }
        val created = when (val result = createCopy(
            sourceId = source.id,
            sourceName = source.name,
            build = { copyId, copyName -> source.copy(id = copyId, name = copyName) },
            derivationBaseId = source.id,
            activate = true,
        )) {
            is StyleMutationResult.Saved -> result
            // Partial (saved inactive), Failed, Rejected and StaleStyle keep their meaning.
            else -> return result
        }
        session.clear()
        session.recordAutoCopy(source.id, created.id)
        // The create above switched the pointer itself; the session owns that
        // active-id change, so the watcher must not drop the entry recorded below.
        session.expectOwnedActiveId(created.id)
        val updated = coordinator.update(created.id, created.revision, transform)
        if (updated is StyleMutationResult.Saved) {
            session.record(
                StyleEditorSession.UndoEntry(
                    created.id,
                    created.document,
                    updated.revision,
                    requiresOwnership = true,
                ),
            )
        }
        return updated
    }

    /**
     * D-116 Q7 (TODO 5b WP03): copies a built-in or user style into a fresh id
     * carrying the full resolved document — the source's stored text merged over
     * its built-in base (D-72) — with the source's D-82 derivation base and an
     * app-generated unique name (Q8). It performs one [StyleMutationCoordinator.create]
     * and does not switch, so the active style and preview do not move. The
     * coordinator's typed result is returned unchanged.
     */
    suspend fun duplicate(id: String): StyleMutationResult {
        val source = when (val read = repository.read(id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(id)
        }
        val baseId = coordinator.derivationBaseFor(id)
            ?: return StyleMutationResult.Failed(
                id,
                "the derivation base of '$id' could not be determined; nothing was written",
            )
        val base = when (val read = repository.read(baseId)) {
            is StyleReadResult.Loaded -> read.document
            else -> return StyleMutationResult.Failed(
                id,
                "the derivation base '$baseId' is unavailable; nothing was written",
            )
        }
        val overlay = when (val text = repository.readText(id)) {
            is StyleTextResult.Loaded -> text.text
            is StyleTextResult.Rejected -> return StyleMutationResult.Rejected(id, text.errors)
            is StyleTextResult.Unreadable -> return StyleMutationResult.Failed(id, text.detail)
            is StyleTextResult.NotFound ->
                return StyleMutationResult.Failed(id, "the style file does not exist")
            is StyleTextResult.InvalidId -> return invalidId(id)
        }
        val resolved = when (val merged = StyleMerger.merge(base, overlay)) {
            is StyleMergeResult.Merged -> merged.document
            is StyleMergeResult.Rejected -> return StyleMutationResult.Rejected(id, merged.errors)
        }
        return createCopy(
            sourceId = id,
            sourceName = source.document.name,
            build = { copyId, copyName -> resolved.copy(id = copyId, name = copyName) },
            derivationBaseId = baseId,
            activate = false,
        )
    }

    /**
     * One copy creation with an app-generated unique name (D-116 Q8). The name
     * is generated against the current listing and re-checked inside the
     * coordinator's mutex, so a racing session that claimed the same generated
     * name makes this retry with a fresh name and id — never a duplicate name,
     * never a silent failure, never a committed copy under a taken name.
     */
    private suspend fun createCopy(
        sourceId: String,
        sourceName: String,
        build: (id: String, name: String) -> StyleDocument,
        derivationBaseId: String,
        activate: Boolean,
    ): StyleMutationResult {
        repeat(COPY_ATTEMPTS) { attempt ->
            val copyId = allocateId(sourceId)
                ?: return StyleMutationResult.Failed(
                    sourceId,
                    "a fresh style id could not be allocated for the copy",
                )
            val copyName = naming.nameFor(sourceName, repository.list().map { it.name })
            val result = coordinator.create(build(copyId, copyName), derivationBaseId, activate)
            if (result is StyleMutationResult.Saved) return result
            if (result !is StyleMutationResult.Rejected ||
                result.errors.none { it.path == NAME_PATH } ||
                attempt == COPY_ATTEMPTS - 1
            ) {
                return result
            }
        }
        return StyleMutationResult.Failed(sourceId, "a unique name for the copy could not be allocated")
    }

    /**
     * D-116 Q8 (TODO 5b WP03): renames a user style through the coordinator with
     * the revision the screen last observed. Names stay unique case-insensitively
     * against [StyleRepository.list] excluding the style itself; blank and taken
     * names are refused with a typed `name` issue and never silently disambiguated.
     * A built-in is refused by the coordinator's existing rule, not by a second one.
     */
    suspend fun rename(target: StyleEditTarget, name: String): StyleMutationResult {
        val trimmed = name.trim()
        val current = repository.read(target.id)
        if (current is StyleReadResult.Loaded && current.origin == StyleOrigin.USER) {
            if (trimmed.isEmpty()) {
                return StyleMutationResult.Rejected(
                    target.id,
                    listOf(StyleIssue(NAME_PATH, "enter a name for the style")),
                )
            }
            val taken = repository.list().any { summary ->
                summary.id != target.id && summary.name.trim().equals(trimmed, ignoreCase = true)
            }
            if (taken) {
                return StyleMutationResult.Rejected(
                    target.id,
                    listOf(StyleIssue(NAME_PATH, "another style is already called '$trimmed'")),
                )
            }
        }
        val before = beforeDocument(target)
        val result = coordinator.rename(target.id, target.revision, trimmed)
        if (result is StyleMutationResult.Saved && before != null) {
            session.record(StyleEditorSession.UndoEntry(target.id, before, result.revision))
        }
        return result
    }

    /**
     * D-118 Q17: pops the newest committed write and restores its previous
     * document through the same coordinator — one `update` carrying the revision
     * currently committed, so an external change makes it `StaleStyle` instead of
     * restoring into the wrong document. An entry recorded by an active-style
     * write requires the pointer to still name its style (or be unset); the
     * coordinator snapshots it inside the write's own critical section, so an
     * undo already past revision validation cannot land after a switch and is
     * refused with a typed `Failed` instead. Only a `Saved` pops the stack;
     * every other shape leaves it untouched, so a failed, stale or refused undo
     * can be retried and never advances or shrinks the history. `null` means the
     * stack is empty. The auto-copy switch, a pick, a delete-active and an
     * external active change clear the stack first, and a deleted style reads as
     * `NotFound` here.
     */
    suspend fun undo(): StyleMutationResult? {
        val entry = session.peek() ?: return null
        val current = when (val read = repository.read(entry.styleId)) {
            is StyleReadResult.Loaded -> read.document
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(entry.styleId)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(entry.styleId, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(entry.styleId, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(entry.styleId)
        }
        val revision = styleRevisionOf(current)
            ?: return StyleMutationResult.Failed(
                entry.styleId,
                "the stored document cannot be normalized; nothing was restored",
            )
        if (revision != entry.committedRevision) {
            return StyleMutationResult.StaleStyle(entry.styleId, entry.committedRevision, revision)
        }
        val result = coordinator.update(
            entry.styleId,
            entry.committedRevision,
            requireActive = entry.requiresOwnership,
        ) { document ->
            entry.previousDocument.copy(id = document.id)
        }
        if (result is StyleMutationResult.Saved) session.pop()
        return result
    }

    /**
     * D-103/D-118 Q15: one reset at [scope] (field, section or all — screen equals
     * section where they coincide in v1) through the coordinator's ordinary
     * reset, recorded as one Undo entry only after the committed write. A
     * built-in is refused by the coordinator and the UI offers no such action.
     */
    suspend fun reset(
        target: StyleEditTarget,
        scope: StyleResetScope,
    ): StyleMutationResult {
        val before = beforeDocument(target)
        val result = coordinator.reset(target.id, target.revision, scope)
        if (result is StyleMutationResult.Saved && before != null) {
            session.record(
                StyleEditorSession.UndoEntry(
                    target.id,
                    before,
                    result.revision,
                    requiresOwnership = true,
                ),
            )
        }
        return result
    }

    /**
     * D-118 Q16: Reset all against the explicitly surfaced [baseId] — the recorded
     * derived built-in named in the confirmation, or the base the user chose when
     * the entry is missing. The coordinator's explicit-base overload never
     * silently falls back, and it requires the pointer to still name the style
     * inside its mutation lock, so a confirmation for a style that is no longer
     * active cannot reset it. The choice is recorded as one Undo entry after the
     * committed write.
     */
    suspend fun resetAll(
        target: StyleEditTarget,
        baseId: String,
    ): StyleMutationResult {
        val before = beforeDocument(target)
        val result = coordinator.reset(
            target.id,
            target.revision,
            StyleResetScope.All,
            baseId,
            requireActive = true,
        )
        if (result is StyleMutationResult.Saved && before != null) {
            session.record(
                StyleEditorSession.UndoEntry(
                    target.id,
                    before,
                    result.revision,
                    requiresOwnership = true,
                ),
            )
        }
        return result
    }

    /**
     * D-110 selected-entry reset: restores only the selected whole block (by
     * unique kind) or button (by validated positional index) from the derived
     * base, through one [commitEdit] (the D-116 Q6 auto-copy included for a
     * built-in). Sibling entries are untouched; an entry that is absent, not
     * unique or out of range in either document is refused with a typed issue
     * before any write, so it can never silently no-op or reset a whole list.
     * No generic array-indexed JSON path grammar is involved — the index only
     * validates and addresses the one selected entry inside the `update`
     * transform.
     */
    suspend fun resetSelectedEntry(
        target: StyleEditTarget,
        surface: StyleEditorPlayerSurface,
        entry: StyleEditorSelectedEntry,
    ): StyleMutationResult {
        val loaded = when (val read = repository.read(target.id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(target.id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(target.id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(target.id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(target.id)
        }
        val baseId = coordinator.derivationBaseFor(target.id)
            ?: return StyleMutationResult.Failed(
                target.id,
                "the derivation base of '${target.id}' could not be determined; nothing was written",
            )
        val base = when (val read = repository.read(baseId)) {
            is StyleReadResult.Loaded -> read.document
            else -> return StyleMutationResult.Failed(
                target.id,
                "the derivation base '$baseId' is unavailable; nothing was written",
            )
        }
        val currentLists = playerLists(loaded.document, surface)
        val baseLists = playerLists(base, surface)
        val path = playerPath(surface)
        return when (entry) {
            is StyleEditorSelectedEntry.Block -> {
                val matches = currentLists.blocks
                    .withIndex()
                    .filter { it.value.kind == entry.kind }
                    .map { it.index }
                if (matches.size != 1) {
                    return StyleMutationResult.Rejected(
                        target.id,
                        listOf(
                            StyleIssue(
                                path,
                                "block kind '${entry.kind}' must appear exactly once in the style " +
                                    "to reset only that block; it appears ${matches.size} times",
                            ),
                        ),
                    )
                }
                val baseBlock = baseLists.blocks.firstOrNull { it.kind == entry.kind }
                    ?: return StyleMutationResult.Rejected(
                        target.id,
                        listOf(StyleIssue(path, "the derivation base carries no '${entry.kind}' block")),
                    )
                val at = matches.single()
                commitEdit(target) { document ->
                    document.withPlayerLists(surface) { blocks, buttons ->
                        blocks.toMutableList().also { it[at] = baseBlock } to buttons
                    }
                }
            }

            is StyleEditorSelectedEntry.Button -> {
                if (entry.index !in currentLists.buttons.indices) {
                    return StyleMutationResult.Rejected(
                        target.id,
                        listOf(
                            StyleIssue(
                                path,
                                "there is no button at position ${entry.index} to reset; " +
                                    "the style has ${currentLists.buttons.size}",
                            ),
                        ),
                    )
                }
                if (entry.index !in baseLists.buttons.indices) {
                    return StyleMutationResult.Rejected(
                        target.id,
                        listOf(
                            StyleIssue(
                                path,
                                "the derivation base has no button at position ${entry.index}",
                            ),
                        ),
                    )
                }
                val baseButton = baseLists.buttons[entry.index]
                commitEdit(target) { document ->
                    document.withPlayerLists(surface) { blocks, buttons ->
                        blocks to buttons.toMutableList().also { it[entry.index] = baseButton }
                    }
                }
            }
        }
    }

    /**
     * TODO 8b: inserts [placeholder] at [caret] of one text slot's template
     * through the ordinary [commitEdit] seam — exactly one `update` for a user
     * style (one session Undo entry on commit, 5d rules unchanged) or the
     * D-116 Q6 auto-copy then one `update` for a built-in. The caret is clamped
     * into the template by [StyleTemplate.insertPlaceholderAtCaret]; the stored
     * result re-decodes, so an out-of-range result cannot land.
     */
    suspend fun insertTemplatePlaceholderAtCaret(
        target: StyleEditTarget,
        surface: StyleEditorPlayerSurface,
        slot: StyleEditorTextSlot,
        caret: Int,
        placeholder: StyleTemplatePlaceholder,
    ): StyleMutationResult = commitEdit(target) { document ->
        withPlayerText(document, surface) { text, topBar ->
            val current = when (slot) {
                StyleEditorTextSlot.TEXT_TITLE -> text.title
                StyleEditorTextSlot.TEXT_SUBTITLE -> text.subtitle
                StyleEditorTextSlot.TOP_BAR_TITLE -> topBar.title
                StyleEditorTextSlot.TOP_BAR_SUBTITLE -> topBar.subtitle
            }
            val updated = current.copy(
                template = StyleTemplate.insertPlaceholderAtCaret(
                    current.template,
                    caret,
                    placeholder,
                ),
            )
            when (slot) {
                StyleEditorTextSlot.TEXT_TITLE -> text.copy(title = updated) to topBar
                StyleEditorTextSlot.TEXT_SUBTITLE -> text.copy(subtitle = updated) to topBar
                StyleEditorTextSlot.TOP_BAR_TITLE -> text to topBar.copy(title = updated)
                StyleEditorTextSlot.TOP_BAR_SUBTITLE -> text to topBar.copy(subtitle = updated)
            }
        }
    }

    /**
     * TODO 8f2: moves one block one position inside [surface]'s stored order
     * through the ordinary [commitEdit] seam. The kind is the stable key
     * (D-110), so the address is unambiguous; a kind the composition does not
     * carry, a zero step and an off-the-end move are refused with a typed
     * `Rejected` before any write, and the committed transform re-finds the
     * kind in the document it is applied to. A reorder can never create a
     * document the decoder rejects, because it changes order only.
     */
    suspend fun moveBlock(
        target: StyleEditTarget,
        surface: StyleEditorPlayerSurface,
        kind: NowPlayingBlockKind,
        offset: Int,
    ): StyleMutationResult {
        val loaded = when (val read = repository.read(target.id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(target.id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(target.id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(target.id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(target.id)
        }
        val blocks = playerLists(loaded.document, surface).blocks
        val index = blocks.indexOfFirst { it.kind == kind }
        if (index < 0) {
            return rejected(
                target.id,
                playerPath(surface),
                "'$kind' is not part of this composition",
            )
        }
        if (offset != -1 && offset != 1) {
            return rejected(
                target.id,
                playerPath(surface),
                "a block can only move one position at a time",
            )
        }
        if (index + offset !in blocks.indices) {
            return rejected(
                target.id,
                playerPath(surface),
                "'$kind' is already at the ${if (offset < 0) "start" else "end"} of this composition",
            )
        }
        return commitEdit(target) { document ->
            document.withPlayerLists(surface) { current, buttons ->
                val at = current.indexOfFirst { it.kind == kind }
                val to = at + offset
                if (at < 0 || to !in current.indices) {
                    current to buttons
                } else {
                    current.toMutableList().also {
                        it[at] = current[to]
                        it[to] = current[at]
                    } to buttons
                }
            }
        }
    }

    /**
     * TODO 8f2: hides or shows one block. Hiding CONTROLS is refused before any
     * write because the plain transform would produce a document the D-90
     * semantic validation rejects; showing any stored block is always allowed,
     * so hiding is reversible. Re-selecting the stored visibility writes
     * nothing (the screen guards it), and the committed transform only flips
     * this one entry's `visible` flag.
     */
    suspend fun setBlockVisible(
        target: StyleEditTarget,
        surface: StyleEditorPlayerSurface,
        kind: NowPlayingBlockKind,
        visible: Boolean,
    ): StyleMutationResult {
        if (kind == NowPlayingBlockKind.CONTROLS && !visible) {
            return rejected(
                target.id,
                playerPath(surface),
                "the CONTROLS block must stay visible so play/pause stays reachable (D-90)",
            )
        }
        val loaded = when (val read = repository.read(target.id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(target.id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(target.id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(target.id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(target.id)
        }
        if (playerLists(loaded.document, surface).blocks.none { it.kind == kind }) {
            return rejected(
                target.id,
                playerPath(surface),
                "'$kind' is not part of this composition",
            )
        }
        return commitEdit(target) { document ->
            document.withPlayerLists(surface) { current, buttons ->
                current.map { block ->
                    if (block.kind == kind) block.copy(visible = visible) else block
                } to buttons
            }
        }
    }

    /**
     * TODO 7c: moves one Home section one position in the stored `home.sections`
     * order through the ordinary [commitEdit] seam — one write, one session
     * Undo entry, and the D-116 Q6 auto-copy for a built-in. The `:style` edit is
     * 7a's `withSectionMoved`, so this seam is the only Home composition write
     * path and the editor adds no second ordering rule; a section the list does
     * not carry, a zero step and an off-the-end move are refused before any write.
     */
    suspend fun moveHomeSection(
        target: StyleEditTarget,
        section: HomeSection,
        offset: Int,
    ): StyleMutationResult {
        val loaded = when (val read = repository.read(target.id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(target.id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(target.id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(target.id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(target.id)
        }
        val index = loaded.document.home.sections.indexOfFirst { it.section == section }
        if (index < 0) {
            return rejected(target.id, HOME_SECTIONS_PATH, "'${section.name}' is not part of this home composition")
        }
        if (offset != -1 && offset != 1) {
            return rejected(target.id, HOME_SECTIONS_PATH, "a home row can only move one position at a time")
        }
        if (index + offset !in loaded.document.home.sections.indices) {
            return rejected(
                target.id,
                HOME_SECTIONS_PATH,
                "'${section.name}' is already at the ${if (offset < 0) "start" else "end"} of this home composition",
            )
        }
        return commitEdit(target) { document ->
            document.copy(
                home = document.home.withSectionMoved(section, offset) ?: document.home,
            )
        }
    }

    /**
     * TODO 7c: hides or shows one Home section in place through [commitEdit], so
     * hiding moves the row to the Hidden rows section and showing it back
     * restores the stored position without a reset. A section the list does not
     * carry, or one that already has that visibility, is refused before any
     * write, so a no-op is never recorded as an undoable edit.
     */
    suspend fun setHomeSectionVisible(
        target: StyleEditTarget,
        section: HomeSection,
        visible: Boolean,
    ): StyleMutationResult {
        val loaded = when (val read = repository.read(target.id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(target.id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(target.id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(target.id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(target.id)
        }
        val entry = loaded.document.home.sections.firstOrNull { it.section == section }
            ?: return rejected(
                target.id,
                HOME_SECTIONS_PATH,
                "'${section.name}' is not part of this home composition",
            )
        if (entry.visible == visible) {
            return rejected(
                target.id,
                HOME_SECTIONS_PATH,
                "'${section.name}' is already ${if (visible) "shown" else "hidden"}",
            )
        }
        return commitEdit(target) { document ->
            document.copy(
                home = document.home.withSectionVisibility(section, visible) ?: document.home,
            )
        }
    }

    /**
     * TODO 7c: steps one Library list's columns one position in one orientation
     * through [commitEdit] (auto-copy included for a built-in). The `:style`
     * seam clamps into the decoder's renderable range and keeps every other
     * list and the spacing pair untouched (D-110); a step the clamp leaves
     * unchanged is refused before any write, so a stepper at the edge never
     * commits a no-op.
     */
    suspend fun stepLibraryColumns(
        target: StyleEditTarget,
        list: LibraryList,
        orientation: StyleEditorLibraryOrientation,
        offset: Int,
    ): StyleMutationResult {
        val isLandscape = orientation == StyleEditorLibraryOrientation.LANDSCAPE
        val path = "pages.${list.documentKey}.columns.${orientation.jsonKey}"
        val loaded = when (val read = repository.read(target.id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(target.id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(target.id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(target.id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(target.id)
        }
        if (offset != -1 && offset != 1) {
            return rejected(target.id, path, "the column count can only change one at a time")
        }
        val current = loaded.document.pages.columnsFor(list, isLandscape)
        if ((current + offset) !in ResolvedListGeometry.RENDERABLE_COLUMNS) {
            return rejected(
                target.id,
                path,
                "the ${list.documentKey} columns are already at the " +
                    "${if (offset < 0) "minimum" else "maximum"} of the renderable range",
            )
        }
        return commitEdit(target) { document ->
            document.copy(pages = document.pages.withColumnStep(list, isLandscape, offset))
        }
    }

    /**
     * Steps one Library surface's spacing one dp in one orientation through
     * [commitEdit]. The `:style` seam clamps into the decoder's renderable range
     * and keeps every other surface and the column pair untouched; a non-unit
     * step, or a step the bounds leave unchanged, is refused before any write.
     */
    suspend fun stepLibrarySpacing(
        target: StyleEditTarget,
        list: LibraryList,
        orientation: StyleEditorLibraryOrientation,
        offset: Int,
    ): StyleMutationResult {
        val isLandscape = orientation == StyleEditorLibraryOrientation.LANDSCAPE
        val path = "pages.${list.documentKey}.spacingDp.${orientation.jsonKey}"
        val loaded = when (val read = repository.read(target.id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(target.id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(target.id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(target.id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(target.id)
        }
        if (offset != -1 && offset != 1) {
            return rejected(target.id, path, "the row spacing can only change by one dp at a time")
        }
        val current = loaded.document.pages.spacingFor(list, isLandscape)
        val next = current + offset
        val bounds = ResolvedListGeometry.RENDERABLE_SPACING
        if (next < bounds.start.value || next > bounds.endInclusive.value) {
            return rejected(
                target.id,
                path,
                "the ${list.documentKey} spacing is already at the " +
                    "${if (offset < 0) "minimum" else "maximum"} of the renderable range",
            )
        }
        return commitEdit(target) { document ->
            document.copy(
                pages = document.pages.withSpacingStep(list, isLandscape, offset.toFloat()),
            )
        }
    }

    /** Sets one detail header's thumbnail style; an unchanged choice writes nothing. */
    suspend fun setHeaderThumbnail(
        target: StyleEditTarget,
        header: StyleEditorLibraryHeader,
        style: HeaderThumbnailStyle,
    ): StyleMutationResult {
        val path = "pages.headerThumbnails.${header.key}"
        val loaded = when (val read = repository.read(target.id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(target.id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(target.id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(target.id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(target.id)
        }
        if (loaded.document.pages.headerThumbnails.styleFor(header) == style) {
            return rejected(target.id, path, "the ${header.key} header already uses that thumbnail style")
        }
        return commitEdit(target) { document ->
            document.copy(
                pages = document.pages.copy(
                    headerThumbnails = document.pages.headerThumbnails.withStyle(header, style),
                ),
            )
        }
    }

    /** Sets one artist-page section's collapsed default; an unchanged value writes nothing. */
    suspend fun setLibraryCollapsed(
        target: StyleEditTarget,
        section: StyleEditorLibraryCollapsedSection,
        collapsed: Boolean,
    ): StyleMutationResult {
        val path = "pages.collapsed.${section.key}"
        val loaded = when (val read = repository.read(target.id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(target.id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(target.id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(target.id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(target.id)
        }
        if (loaded.document.pages.collapsed.isCollapsed(section) == collapsed) {
            return rejected(target.id, path, "the ${section.key} section already has that state")
        }
        return commitEdit(target) { document ->
            document.copy(
                pages = document.pages.copy(
                    collapsed = document.pages.collapsed.withCollapsed(section, collapsed),
                ),
            )
        }
    }

    /** Shows or hides the Library section item count; an unchanged choice writes nothing. */
    suspend fun setLibraryShowItemCount(
        target: StyleEditTarget,
        visible: Boolean,
    ): StyleMutationResult {
        val path = "pages.chrome.showItemCount"
        val loaded = when (val read = repository.read(target.id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(target.id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(target.id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(target.id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(target.id)
        }
        if (loaded.document.pages.chrome.showItemCount == visible) {
            return rejected(target.id, path, "the Library item count already has that state")
        }
        return commitEdit(target) { document ->
            document.copy(
                pages = document.pages.copy(
                    chrome = document.pages.chrome.copy(showItemCount = visible),
                ),
            )
        }
    }

    /** Sets the ordered row-info song fields (at most two, unique); unchanged/invalid writes nothing. */
    suspend fun setLibrarySongInfo(
        target: StyleEditTarget,
        fields: List<RowInfoField>,
    ): StyleMutationResult {
        val path = "pages.metadata.songInfo"
        if (fields.size > MAX_SONG_INFO_FIELDS) {
            return rejected(target.id, path, "at most two row info fields can be shown")
        }
        if (fields.distinct().size != fields.size) {
            return rejected(target.id, path, "each row info field can be shown only once")
        }
        val loaded = when (val read = repository.read(target.id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(target.id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(target.id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(target.id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(target.id)
        }
        if (loaded.document.pages.metadata.songInfo == fields) {
            return rejected(target.id, path, "the row info fields already have that value")
        }
        return commitEdit(target) { document ->
            document.copy(
                pages = document.pages.copy(
                    metadata = document.pages.metadata.copy(songInfo = fields),
                ),
            )
        }
    }

    /**
     * Shows or hides the remaining-time label on one expanded player surface.
     * Compact has no control; an unchanged value writes nothing.
     */
    suspend fun setShowRemainingTime(
        target: StyleEditTarget,
        surface: StyleEditorPlayerSurface,
        enabled: Boolean,
    ): StyleMutationResult {
        if (surface == StyleEditorPlayerSurface.COMPACT) {
            return rejected(
                target.id,
                "nowPlaying.compact.progress.showRemainingTime",
                "the compact player does not offer a remaining-time control",
            )
        }
        val path = when (surface) {
            StyleEditorPlayerSurface.EXPANDED_PORTRAIT ->
                "nowPlaying.expanded.portrait.progress.showRemainingTime"

            StyleEditorPlayerSurface.EXPANDED_LANDSCAPE ->
                "nowPlaying.expanded.landscape.progress.showRemainingTime"

            StyleEditorPlayerSurface.COMPACT -> error("compact handled above")
        }
        val loaded = when (val read = repository.read(target.id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(target.id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(target.id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(target.id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(target.id)
        }
        val current = when (surface) {
            StyleEditorPlayerSurface.EXPANDED_PORTRAIT ->
                loaded.document.nowPlaying.expanded.portrait.progress.showRemainingTime

            StyleEditorPlayerSurface.EXPANDED_LANDSCAPE ->
                loaded.document.nowPlaying.expanded.landscape.progress.showRemainingTime

            StyleEditorPlayerSurface.COMPACT -> error("compact handled above")
        }
        if (current == enabled) {
            return rejected(target.id, path, "the remaining time already has that state")
        }
        return commitEdit(target) { document ->
            when (surface) {
                StyleEditorPlayerSurface.EXPANDED_PORTRAIT -> document.copy(
                    nowPlaying = document.nowPlaying.copy(
                        expanded = document.nowPlaying.expanded.copy(
                            portrait = document.nowPlaying.expanded.portrait.copy(
                                progress = document.nowPlaying.expanded.portrait.progress.copy(
                                    showRemainingTime = enabled,
                                ),
                            ),
                        ),
                    ),
                )

                StyleEditorPlayerSurface.EXPANDED_LANDSCAPE -> document.copy(
                    nowPlaying = document.nowPlaying.copy(
                        expanded = document.nowPlaying.expanded.copy(
                            landscape = document.nowPlaying.expanded.landscape.copy(
                                progress = document.nowPlaying.expanded.landscape.progress.copy(
                                    showRemainingTime = enabled,
                                ),
                            ),
                        ),
                    ),
                )

                StyleEditorPlayerSurface.COMPACT -> document
            }
        }
    }

    /**
     * TODO 8f2: inserts one block of an allowed kind at the end of the stored
     * order through [commitEdit]. Block kinds are unique per composition (F-19),
     * so an insert of a kind that is already present is refused before any
     * write; every other kind is a valid additive document, and the transform
     * re-checks before appending so a raced document cannot gain a duplicate.
     */
    suspend fun insertBlock(
        target: StyleEditTarget,
        surface: StyleEditorPlayerSurface,
        kind: NowPlayingBlockKind,
    ): StyleMutationResult {
        val loaded = when (val read = repository.read(target.id)) {
            is StyleReadResult.Loaded -> read
            is StyleReadResult.NotFound -> return StyleMutationResult.NotFound(target.id)
            is StyleReadResult.Rejected -> return StyleMutationResult.Rejected(target.id, read.errors)
            is StyleReadResult.Unreadable -> return StyleMutationResult.Failed(target.id, read.detail)
            is StyleReadResult.InvalidId -> return invalidId(target.id)
        }
        if (playerLists(loaded.document, surface).blocks.any { it.kind == kind }) {
            return rejected(
                target.id,
                playerPath(surface),
                "'$kind' is already part of this composition",
            )
        }
        return commitEdit(target) { document ->
            document.withPlayerLists(surface) { current, buttons ->
                if (current.any { it.kind == kind }) {
                    current to buttons
                } else {
                    (current + NowPlayingBlock(kind)) to buttons
                }
            }
        }
    }

    /**
     * TODO 5b WP04 ordinary delete: exactly one
     * [StyleMutationCoordinator.delete] and the coordinator's typed result
     * unchanged. A built-in id is refused by the coordinator's own rule; the
     * screen simply offers no affordance for one.
     */
    suspend fun delete(id: String): StyleMutationResult = coordinator.delete(id)

    /**
     * D-97/F-41 recovery commands for a damaged user file. They are distinct
     * from the validated commands above: each delegates to its coordinator
     * recovery command exactly once and returns the typed result unchanged, so a
     * damaged document can never be routed through ordinary validation.
     */
    suspend fun deleteDamaged(id: String): StyleMutationResult = coordinator.deleteDamaged(id)

    suspend fun resetDamagedToDefault(id: String): StyleMutationResult =
        coordinator.resetDamagedToDefault(id)

    /** The raw, non-decoding support export of a damaged user file. */
    suspend fun exportRaw(id: String): StyleRawResult = coordinator.exportRaw(id)

    private fun invalidId(id: String): StyleMutationResult = StyleMutationResult.Rejected(
        id,
        listOf(StyleIssue("id", "invalid style id '$id'")),
    )

    private fun rejected(id: String, path: String, detail: String): StyleMutationResult =
        StyleMutationResult.Rejected(id, listOf(StyleIssue(path, detail)))

    /**
     * The document as it was before a command, but only when it is exactly the
     * one the target's revision observes; anything else is `null` so a raced
     * snapshot is never recorded as an undoable "before".
     */
    private fun beforeDocument(target: StyleEditTarget): StyleDocument? =
        (repository.read(target.id) as? StyleReadResult.Loaded)
            ?.document
            ?.takeIf { styleRevisionOf(it) == target.revision }

    private data class PlayerLists(
        val blocks: List<NowPlayingBlock>,
        val buttons: List<StyleControlButton>,
    )

    private fun playerLists(document: StyleDocument, surface: StyleEditorPlayerSurface): PlayerLists =
        when (surface) {
            StyleEditorPlayerSurface.COMPACT -> PlayerLists(
                document.nowPlaying.compact.blocks,
                document.nowPlaying.compact.buttons,
            )

            StyleEditorPlayerSurface.EXPANDED_PORTRAIT -> PlayerLists(
                document.nowPlaying.expanded.portrait.blocks,
                document.nowPlaying.expanded.portrait.buttons,
            )

            StyleEditorPlayerSurface.EXPANDED_LANDSCAPE -> PlayerLists(
                document.nowPlaying.expanded.landscape.blocks,
                document.nowPlaying.expanded.landscape.buttons,
            )
        }

    /**
     * Reads and replaces the `text` and `topBar.text` blocks of one surface,
     * mirroring [withPlayerLists] for the block/button lists.
     */
    private fun withPlayerText(
        document: StyleDocument,
        surface: StyleEditorPlayerSurface,
        replace: (text: StyleTextBlocks, topBar: StyleTextBlocks) -> Pair<StyleTextBlocks, StyleTextBlocks>,
    ): StyleDocument {
        val (currentText, currentTopBar) = when (surface) {
            StyleEditorPlayerSurface.COMPACT ->
                document.nowPlaying.compact.text to document.nowPlaying.compact.topBar.text

            StyleEditorPlayerSurface.EXPANDED_PORTRAIT ->
                document.nowPlaying.expanded.portrait.text to
                    document.nowPlaying.expanded.portrait.topBar.text

            StyleEditorPlayerSurface.EXPANDED_LANDSCAPE ->
                document.nowPlaying.expanded.landscape.text to
                    document.nowPlaying.expanded.landscape.topBar.text
        }
        val (text, topBar) = replace(currentText, currentTopBar)
        return when (surface) {
            StyleEditorPlayerSurface.COMPACT -> document.copy(
                nowPlaying = document.nowPlaying.copy(
                    compact = document.nowPlaying.compact.copy(
                        text = text,
                        topBar = document.nowPlaying.compact.topBar.copy(text = topBar),
                    ),
                ),
            )

            StyleEditorPlayerSurface.EXPANDED_PORTRAIT -> document.copy(
                nowPlaying = document.nowPlaying.copy(
                    expanded = document.nowPlaying.expanded.copy(
                        portrait = document.nowPlaying.expanded.portrait.copy(
                            text = text,
                            topBar = document.nowPlaying.expanded.portrait.topBar.copy(text = topBar),
                        ),
                    ),
                ),
            )

            StyleEditorPlayerSurface.EXPANDED_LANDSCAPE -> document.copy(
                nowPlaying = document.nowPlaying.copy(
                    expanded = document.nowPlaying.expanded.copy(
                        landscape = document.nowPlaying.expanded.landscape.copy(
                            text = text,
                            topBar = document.nowPlaying.expanded.landscape.topBar.copy(text = topBar),
                        ),
                    ),
                ),
            )
        }
    }

    /** The decoder-style dotted label of a surface's entry lists; not a reset path grammar. */
    private fun playerPath(surface: StyleEditorPlayerSurface): String = when (surface) {
        StyleEditorPlayerSurface.COMPACT -> "nowPlaying.compact.blocks"
        StyleEditorPlayerSurface.EXPANDED_PORTRAIT -> "nowPlaying.expanded.portrait.blocks"
        StyleEditorPlayerSurface.EXPANDED_LANDSCAPE -> "nowPlaying.expanded.landscape.blocks"
    }

    private fun allocateId(baseId: String): String? {
        val now = clock()
        repeat(ID_ATTEMPTS) { attempt ->
            val candidate = newId.next(baseId, now, attempt)
            if (repository.read(candidate) is StyleReadResult.NotFound) return candidate
        }
        return null
    }

    private companion object {
        const val HOME_SECTIONS_PATH = "home.sections"
        const val MAX_SONG_INFO_FIELDS = 2
        const val ID_ATTEMPTS = 8
        const val NAME_PATH = "name"
        const val COPY_ATTEMPTS = 3
    }
}
