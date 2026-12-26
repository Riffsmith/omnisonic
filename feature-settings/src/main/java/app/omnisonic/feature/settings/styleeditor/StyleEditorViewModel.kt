package app.omnisonic.feature.settings.styleeditor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.omnisonic.core.data.backup.BackupDocumentSink
import app.omnisonic.core.data.style.SafStyleImportSource
import app.omnisonic.core.data.style.StyleExportResult
import app.omnisonic.core.data.style.StyleImportOrigin
import app.omnisonic.core.data.style.StyleImportResult
import app.omnisonic.core.data.style.StyleImportService
import app.omnisonic.core.data.style.StyleImportSource
import app.omnisonic.core.data.style.StyleMutationCoordinator
import app.omnisonic.core.data.style.StyleMutationResult
import app.omnisonic.core.data.style.StyleOrigin
import app.omnisonic.core.data.style.StyleListEntry
import app.omnisonic.core.data.style.StyleProfileState
import app.omnisonic.core.data.style.StyleProfileStore
import app.omnisonic.core.data.style.StyleRawResult
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.data.style.StyleRepository
import app.omnisonic.core.data.style.StyleResetScope
import app.omnisonic.core.data.style.StyleRevision
import app.omnisonic.core.data.style.StyleSection
import app.omnisonic.core.data.style.isOwnershipRefusal
import app.omnisonic.core.data.style.styleRevisionOf
import app.omnisonic.core.model.style.ColorContrast
import app.omnisonic.core.model.style.CompactPlayerSize
import app.omnisonic.core.model.style.ColorPalette
import app.omnisonic.core.model.style.ColorSource
import app.omnisonic.core.model.style.CornerRoundness
import app.omnisonic.core.model.style.HeaderThumbnailStyle
import app.omnisonic.core.model.style.HomeSection
import app.omnisonic.core.model.style.NavTab
import app.omnisonic.core.model.style.NavigationType
import app.omnisonic.core.model.style.NowPlayingBlockKind
import app.omnisonic.core.model.style.QualityTier
import app.omnisonic.core.model.style.RowInfoField
import app.omnisonic.core.model.style.StyleApp
import app.omnisonic.core.model.style.StyleColorChoice
import app.omnisonic.core.model.style.StyleColorRole
import app.omnisonic.core.model.style.StyleCompactGeometry
import app.omnisonic.core.model.style.StyleCompactPlayer
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleFontFamilies
import app.omnisonic.core.model.style.StyleInsets
import app.omnisonic.core.model.style.StyleNavigation
import app.omnisonic.core.model.style.StylePages
import app.omnisonic.core.model.style.StyleSeek
import app.omnisonic.core.model.style.StyleTemplatePlaceholder
import app.omnisonic.core.model.style.StyleThumbnail
import app.omnisonic.core.model.style.ThumbnailRotation
import app.omnisonic.core.model.style.ThumbnailShape
import app.omnisonic.core.model.style.navigationSemanticIssues
import app.omnisonic.core.model.style.nowPlayingSemanticIssues
import app.omnisonic.style.ColorSeed
import app.omnisonic.style.CompactPlayerCapabilities
import app.omnisonic.style.DefaultStyleTokens
import app.omnisonic.style.ObservableStyleTokenSource
import app.omnisonic.style.StyleTokenResolver
import app.omnisonic.style.LibraryList
import app.omnisonic.style.StyleTokens
import app.omnisonic.style.columnsFor
import app.omnisonic.style.resolveHomeLayout
import app.omnisonic.style.spacingFor
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Whether a Styles row is a usable style or a damaged user file (D-97/F-41). */
enum class StyleEditorEntryKind { VALID, DAMAGED }

/**
 * One row of the Styles list: the id the coordinator takes, the name the user
 * sees and whether the row is a shipped built-in or a user style. The list is
 * read through [StyleRepository.listing], so built-ins and custom styles arrive
 * in repository order, a damaged user file is surfaced instead of skipped, and
 * no row holds its own preview (`docs/omnisonic/style/style-editor.md` §6, §8,
 * D-116 Q7/Q9, D-97). [modifiedAt] is a user file's last modified time and null
 * for a built-in; [damageDetail] is path-qualified and only set on a damaged
 * row, which is never pickable as a style.
 */
data class StyleEditorStyleEntry(
    val id: String,
    val name: String,
    val origin: StyleOrigin = StyleOrigin.USER,
    val kind: StyleEditorEntryKind = StyleEditorEntryKind.VALID,
    val modifiedAt: Long? = null,
    val damageDetail: String? = null,
    val damagePath: String? = null,
)

/**
 * Why a pick did not apply. Typed, so the screen can tell a refused candidate
 * from a pointer write that failed and never has to render a failed switch as
 * applied (`style-editor.md` §1.2).
 */
sealed interface StyleEditorSwitchFailure {

    val styleId: String

    val message: String

    /** [StyleMutationResult.Rejected]: the candidate could not be applied. */
    data class Rejected(
        override val styleId: String,
        override val message: String,
    ) : StyleEditorSwitchFailure

    /** [StyleMutationResult.Failed]: the pointer write did not happen. */
    data class Failed(
        override val styleId: String,
        override val message: String,
    ) : StyleEditorSwitchFailure
}

/**
 * Which lifecycle command a typed failure belongs to: duplicate/rename
 * (D-116 Q7/Q8, WP03) and delete/recovery (D-97, WP04).
 */
enum class StyleEditorCommandKind {
    DUPLICATE,
    RENAME,
    DELETE,
    RECOVERY_DELETE,
    RECOVERY_RESET,
    RECOVERY_EXPORT,
    RESET_ALL,
    RESET_SCREEN,
    INSERT_TEMPLATE,
    MOVE_BLOCK,
    SET_BLOCK_VISIBLE,
    INSERT_BLOCK,
    RESET_BLOCK,
    RESET_BUTTON,
    MOVE_SECTION,
    SET_SECTION_VISIBLE,
    SET_LIBRARY_COLUMNS,
    SET_LIBRARY_SPACING,
    SET_LIBRARY_HEADER_THUMBNAIL,
    SET_LIBRARY_COLLAPSED,
    SET_LIBRARY_ITEM_COUNT,
    SET_LIBRARY_SONG_INFO,
    RESET_LIBRARY_FIELD,
    RESET_LIBRARY,
    SET_SHOW_REMAINING_TIME,
    RESET_SHOW_REMAINING_TIME,
    EDIT_NAVIGATION,
    RESET_NAVIGATION,
}

/** What the confirmation dialog in front of a permanent action will do. */
enum class StyleEditorConfirmAction { DELETE, RECOVERY_DELETE, RESET_TO_DEFAULT }

/** The permanent action awaiting confirmation; the dialog names it explicitly. */
data class StyleEditorConfirmTarget(
    val styleId: String,
    val styleName: String,
    val action: StyleEditorConfirmAction,
)

/** The raw support export of a damaged user file, byte-for-byte as stored. */
data class StyleEditorRawExport(
    val styleId: String,
    val fileName: String,
    val bytes: ByteArray,
)

/**
 * Why the resolved default is the style the app is painting although the user
 * selected something else (or deleted what was selected).
 */
enum class StyleEditorFallbackReason { DAMAGED_SELECTION, DELETED_SELECTION }

/**
 * A duplicate or rename that did not land, with the coordinator's own detail.
 * The screen renders it as "not applied", never as a silent success. [partial]
 * marks a `Partial` outcome: the style file may have committed while a companion
 * step (derivation metadata, pointer) failed, so the copy can exist without
 * being active and the failure text must not claim "nothing was added".
 */
data class StyleEditorCommandFailure(
    val kind: StyleEditorCommandKind,
    val styleId: String,
    val message: String,
    val partial: Boolean = false,
)

/**
 * The Styles sub-screen state (D-116 Q9): the valid styles in repository order,
 * the style actually applied (the resolved profile, so a fallback is marked
 * truthfully), one preview token set for that active style — never one per row —
 * plus the in-flight pick and the last typed failure. WP03 adds the in-flight
 * duplicate/rename, its typed failure and the rename dialog's id and draft.
 * WP04 adds damaged rows, the confirmation target of a permanent action, the
 * raw export payload and the fallback notice.
 */
data class StyleEditorStylesState(
    val entries: List<StyleEditorStyleEntry> = emptyList(),
    val activeId: String? = null,
    val activeStyleName: String? = null,
    val previewTokens: StyleTokens = DefaultStyleTokens,
    val pendingStyleId: String? = null,
    val failure: StyleEditorSwitchFailure? = null,
    val pendingCommandId: String? = null,
    val commandFailure: StyleEditorCommandFailure? = null,
    val renameTargetId: String? = null,
    val renameDraft: String = "",
    val fallbackReason: StyleEditorFallbackReason? = null,
    val confirmTarget: StyleEditorConfirmTarget? = null,
    val rawExport: StyleEditorRawExport? = null,
)

/** Why a hub notice is shown: a stale target or a write that did not land. */
enum class StyleEditorHubNoticeKind { STALE, FAILED }

/**
 * A hub-level notice for an undo/reset outcome that did not land (D-118 Q17,
 * review §10 copy). `STALE` asks to reload or keep editing; `FAILED` keeps the
 * previous style applied.
 */
data class StyleEditorHubNotice(
    val kind: StyleEditorHubNoticeKind,
    val message: String,
)

/** One base-style option of the Reset all dialog: a shipped built-in. */
data class StyleEditorBaseOption(
    val id: String,
    val name: String,
)

/**
 * D-118 Q16: the Reset all confirmation (review §10 copy). [recordedBaseId] is
 * the recorded derived built-in the dialog names; when it is `null` the
 * derivation metadata is missing and the user must explicitly pick one of
 * [baseOptions] — the application default first — before anything is applied.
 * [selectedBaseId] is the base the confirm will reset to.
 */
data class StyleEditorResetAllDialog(
    val styleId: String,
    val revision: StyleRevision,
    val styleName: String,
    val recordedBaseId: String?,
    val baseOptions: List<StyleEditorBaseOption>,
    val selectedBaseId: String,
)

/**
 * Hub state for the active style: its name and the live preview tokens read
 * from the same profile-backed source the app theme follows, so the preview
 * repaints with the store (D-79/D-80). Scoped to the `styleEditor` back stack
 * entry by the shell, so the hub and every area sub-screen share one session
 * (D-114 Q1 back chain). TODO 5d adds the session Undo affordance, the hub
 * notice and the Reset all state (D-118).
 */
data class StyleEditorHubState(
    val activeStyleName: String? = null,
    val previewTokens: StyleTokens = DefaultStyleTokens,
    val undoAvailable: Boolean = false,
    val areas: List<StyleEditorArea> = EditorAreas,
    val notice: StyleEditorHubNotice? = null,
    val resetAllAvailable: Boolean = false,
    val resetAllPending: Boolean = false,
    val resetAllDialog: StyleEditorResetAllDialog? = null,
    val resetAllFailure: StyleEditorCommandFailure? = null,
)

private val EditorAreas: List<StyleEditorArea> = StyleEditorArea.entries.toList()

@HiltViewModel
class StyleEditorViewModel @Inject constructor(
    private val profileStore: StyleProfileStore,
    tokenSource: ObservableStyleTokenSource,
    private val repository: StyleRepository,
    private val coordinator: StyleMutationCoordinator,
    // T8E2-003: document reads and writes are file I/O; they never run on Main.
    @StyleEditorIo     private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val navigationWarningPreferences: NavigationWarningPreferences =
        InMemoryNavigationWarningPreferences(),
) : ViewModel() {

    private val session = StyleEditorSession()

    private val commands = StyleEditorCommands(repository, coordinator, session)

    /**
     * TODO 5e: the bounded, strict-UTF-8 import pipeline, and the only seam the
     * Import/export area writes through. It uses the route's document I/O
     * dispatcher, so reading a picked file never runs on Main.
     */
    private val importService = StyleImportService(
        coordinator = coordinator,
        defaultStyleId = coordinator.defaultBaseId(),
        ioDispatcher = ioDispatcher,
    )

    private val importBusy = MutableStateFlow(false)

    private val exportBusy = MutableStateFlow(false)

    private val importReport = MutableStateFlow<StyleEditorImportReport?>(null)

    private val importFailure = MutableStateFlow<StyleEditorImportFailure?>(null)

    private val importUseFailure = MutableStateFlow<String?>(null)

    private val exportMessage = MutableStateFlow<String?>(null)

    private val exportFailure = MutableStateFlow<String?>(null)

        /** One Advanced read: the export text or its typed read failure. */
    private data class AdvancedRead(
        val document: StyleEditorAdvancedDocument?,
        val failure: String?,
    )

    /**
     * TODO 5f/D-104: the Advanced view's document is exactly
     * `exportNormalized`'s text, refreshed after every committed write. It is
     * never edited here and never re-serialized. The read runs only while
     * something observes [advancedState], so an editor screen that never opens
     * Advanced does no extra document I/O.
     */
    private val advancedRead: Flow<AdvancedRead> = profileStore.activeProfile
        .map { profile ->
            val id = (profile as? StyleProfileState.Resolved)?.document?.id
            if (id == null) {
                AdvancedRead(document = null, failure = null)
            } else {
                when (val export = coordinator.exportNormalized(id)) {
                    is StyleExportResult.Exported -> AdvancedRead(
                        document = StyleEditorAdvancedDocument(
                            styleId = export.id,
                            styleName = export.name,
                            text = export.text,
                        ),
                        failure = null,
                    )

                    else -> AdvancedRead(
                        document = null,
                        failure = exportFailureFor(export, id),
                    )
                }
            }
        }
        .flowOn(ioDispatcher)


    /**
     * The session's committed-write count (TODO 8e2): a no-op reset must not add
     * an Undo entry, so a test asserts this counter directly instead of
     * inferring it from the repository write count.
     */
    internal val sessionUndoCount: StateFlow<Int> = session.undoCount

    private val pendingStyleId = MutableStateFlow<String?>(null)

    private val hubNotice = MutableStateFlow<StyleEditorHubNotice?>(null)

    private val undoPending = MutableStateFlow(false)

    private val resetAllDialog = MutableStateFlow<StyleEditorResetAllDialog?>(null)

    private val resetAllPending = MutableStateFlow(false)

    private val resetAllFailure = MutableStateFlow<StyleEditorCommandFailure?>(null)

    init {
        // D-118 Q17: an externally observed active change drops the session
        // Undo stack. The session's own pick and the auto-copy switch clear it
        // explicitly as well; this watcher covers changes from anywhere else
        // (another screen, a restore, a delete-active that cleared the pointer).
        viewModelScope.launch {
            var previousId: String? = null
            var initialized = false
            profileStore.activeId.collect { id ->
                if (initialized && id != previousId) {
                    // The session's own D-116 Q6 auto-copy switch is not an
                    // external change; it must not drop the entry the auto-copy
                    // records right after.
                    val owned = id != null && session.consumeOwnedActiveId(id)
                    if (!owned) {
                        session.clear()
                        resetAllDialog.value = null
                        resetAllFailure.value = null
                        // A transition to null is the delete-active pointer clear;
                        // the notice set by confirm() must survive it. Only a new
                        // selection (non-null id) retires the notice.
                        if (id != null) deletedActiveStyle.value = false
                    }
                }
                previousId = id
                initialized = true
            }
        }
    }

    private val switchFailure = MutableStateFlow<StyleEditorSwitchFailure?>(null)

    private val pendingCommandId = MutableStateFlow<String?>(null)

    private val commandFailure = MutableStateFlow<StyleEditorCommandFailure?>(null)

    private val renameTargetId = MutableStateFlow<String?>(null)

    private val renameDraft = MutableStateFlow("")

    private val confirmTarget = MutableStateFlow<StyleEditorConfirmTarget?>(null)

    private val rawExport = MutableStateFlow<StyleEditorRawExport?>(null)

    private val appearancePending = MutableStateFlow<StyleEditorAppearanceField?>(null)

    private val appearanceFailure = MutableStateFlow<StyleEditorAppearanceFailure?>(null)

    private val appearanceScreenPending = MutableStateFlow(false)

    private val appearanceScreenFailure = MutableStateFlow<StyleEditorCommandFailure?>(null)

    private val backgroundPending = MutableStateFlow<StyleEditorBackgroundField?>(null)

    /**
     * T8R-E5: a reset is deciding whether it has anything to write. It holds
     * this instead of [backgroundPending] so the no-op path never publishes a
     * pending field, and a second click still cannot start a concurrent reset.
     */
    private var backgroundResetInFlight = false

    private val backgroundFailure = MutableStateFlow<StyleEditorBackgroundFailure?>(null)

    private val compactPending = MutableStateFlow<StyleEditorCompactField?>(null)

    private val compactFailure = MutableStateFlow<StyleEditorCompactFailure?>(null)

    private val templateInsertFailure = MutableStateFlow<StyleEditorCommandFailure?>(null)

    private val homePending = MutableStateFlow(false)

    private val homeFailure = MutableStateFlow<StyleEditorCommandFailure?>(null)

    private val libraryPending = MutableStateFlow(false)

    private val libraryFailure = MutableStateFlow<StyleEditorCommandFailure?>(null)

    private val navigationPending = MutableStateFlow(false)

    private val navigationFailure = MutableStateFlow<StyleEditorCommandFailure?>(null)

    private val hideSettingsWarningDialog = MutableStateFlow(false)

    private val hideSettingsInlineWarning = MutableStateFlow(false)

    private val nowPlayingSurface = MutableStateFlow(StyleEditorPlayerSurface.COMPACT)

    private val nowPlayingPending = MutableStateFlow(false)

    private val nowPlayingFailure = MutableStateFlow<StyleEditorCommandFailure?>(null)

    /**
     * TODO 8b: an editor insert-at-caret is in flight (consumed by the 8f2 area
     * screen). T8R-F3: it shares the one Now-playing operation gate, so a
     * layout command and a template insert can never enter concurrently.
     */
    val templateInsertInFlight: StateFlow<Boolean> = nowPlayingPending

    /** TODO 8b: the typed failure of the last template insert, if it did not land. */
    val templateInsertFailureFlow: StateFlow<StyleEditorCommandFailure?> = templateInsertFailure

    /** Set when a delete removed the style the store was pointing at. */
    private val deletedActiveStyle = MutableStateFlow(false)

    val hubState: StateFlow<StyleEditorHubState> = combine(
        listOf(
            profileStore.activeProfile,
            tokenSource.tokenFlow,
            session.undoCount,
            repository.changes,
            hubNotice,
            resetAllDialog,
            resetAllPending,
            resetAllFailure,
        ),
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val profile = values[0] as StyleProfileState
        @Suppress("UNCHECKED_CAST")
        val tokens = values[1] as StyleTokens
        val undoCount = values[2] as Int
        val notice = values[4] as StyleEditorHubNotice?
        val dialog = values[5] as StyleEditorResetAllDialog?
        val resetPending = values[6] as Boolean
        val resetFailure = values[7] as StyleEditorCommandFailure?
        val active = profile as? StyleProfileState.Resolved
        val activeId = active?.document?.id
        StyleEditorHubState(
            activeStyleName = active?.document?.name,
            previewTokens = tokens,
            undoAvailable = undoCount > 0,
            notice = notice,
            resetAllAvailable = activeId?.let(::canResetAll) == true,
            resetAllPending = resetPending,
            resetAllDialog = dialog,
            resetAllFailure = resetFailure,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StyleEditorHubState())

    /**
     * The Styles list is read-only: entries come from [StyleRepository.listing], the
     * active style from the resolved profile, and [repository]'s change flow
     * re-lists after a write or delete (for example a WP01 auto-copy). The single
     * [StyleEditorStylesState.previewTokens] follows the active profile, so the
     * screen owns exactly one preview card.
     */
    private val pickState = combine(
        pendingStyleId,
        switchFailure,
        profileStore.activeId,
    ) { pending, failure, pointer ->
        PickState(pending, failure, pointer)
    }

    private val lifecycleState = combine(
        pendingCommandId,
        commandFailure,
        renameTargetId,
        renameDraft,
        combine(confirmTarget, rawExport, deletedActiveStyle) { target, export, deleted ->
            DialogState(target, export, deleted)
        },
    ) { pending, failure, target, draft, dialog ->
        LifecycleState(
            pendingId = pending,
            failure = failure,
            renameTargetId = target,
            renameDraft = draft,
            confirmTarget = dialog.confirmTarget,
            rawExport = dialog.rawExport,
            deletedActiveStyle = dialog.deletedActiveStyle,
        )
    }

    val stylesState: StateFlow<StyleEditorStylesState> = combine(
        profileStore.activeProfile,
        tokenSource.tokenFlow,
        repository.changes,
        pickState,
        lifecycleState,
    ) { profile, tokens, _, pick, lifecycle ->
        val active = profile as? StyleProfileState.Resolved
        val entries = repository.listing().map { entry ->
            when (entry) {
                is StyleListEntry.Valid -> StyleEditorStyleEntry(
                    id = entry.id,
                    name = entry.name,
                    origin = entry.origin,
                    kind = StyleEditorEntryKind.VALID,
                    modifiedAt = entry.modifiedAt,
                )

                is StyleListEntry.Damaged -> StyleEditorStyleEntry(
                    id = entry.id,
                    name = entry.id,
                    origin = StyleOrigin.USER,
                    kind = StyleEditorEntryKind.DAMAGED,
                    modifiedAt = entry.modifiedAt,
                    damageDetail = entry.detail,
                    damagePath = entry.path,
                )
            }
        }
        val damagedIds = entries
            .filter { it.kind == StyleEditorEntryKind.DAMAGED }
            .map { it.id }
            .toSet()
        val fallbackReason = when {
            pick.activePointer != null && pick.activePointer in damagedIds ->
                StyleEditorFallbackReason.DAMAGED_SELECTION

            lifecycle.deletedActiveStyle -> StyleEditorFallbackReason.DELETED_SELECTION

            else -> null
        }
        StyleEditorStylesState(
            entries = entries,
            activeId = active?.document?.id,
            activeStyleName = active?.document?.name,
            previewTokens = tokens,
            pendingStyleId = pick.pendingId,
            failure = pick.failure,
            pendingCommandId = lifecycle.pendingId,
            commandFailure = lifecycle.failure,
            renameTargetId = lifecycle.renameTargetId,
            renameDraft = lifecycle.renameDraft,
            fallbackReason = fallbackReason,
            confirmTarget = lifecycle.confirmTarget,
            rawExport = lifecycle.rawExport,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StyleEditorStylesState())

    /**
     * The Import/export area (TODO 5e). The active style is the export subject;
     * the report, failure and export rows are all transient session state, so
     * nothing here is persisted with the style (D-84).
     */
    val importExportState: StateFlow<StyleEditorImportExportState> = combine(
        listOf(
            profileStore.activeProfile,
            importBusy,
            exportBusy,
            importReport,
            importFailure,
            importUseFailure,
            exportMessage,
            exportFailure,
        ),
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val profile = values[0] as StyleProfileState
        val active = profile as? StyleProfileState.Resolved
        StyleEditorImportExportState(
            activeStyleId = active?.document?.id,
            activeStyleName = active?.document?.name,
            importing = values[1] as Boolean,
            exporting = values[2] as Boolean,
            report = values[3] as StyleEditorImportReport?,
            failure = values[4] as StyleEditorImportFailure?,
            useFailure = values[5] as String?,
            exportMessage = values[6] as String?,
            exportFailure = values[7] as String?,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StyleEditorImportExportState())

    /**
     * The Advanced sub-screen's state: the effective document (D-104), its
     * transient last import report and the last typed error. The document is
     * filtered to the active style so a switch never leaves the previous bytes
     * on screen.
     */
    val advancedState: StateFlow<StyleEditorAdvancedState> = combine(
        listOf(
            profileStore.activeProfile,
            advancedRead,
            importReport,
            importFailure,
            commandFailure,
            exportFailure,
        ),
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val profile = values[0] as StyleProfileState
        val active = profile as? StyleProfileState.Resolved
        val activeId = active?.document?.id
        val read = values[1] as AdvancedRead
        val document = read.document?.takeIf { it.styleId == activeId }
        val report = values[2] as StyleEditorImportReport?
        val importError = values[3] as StyleEditorImportFailure?
        val commandError = values[4] as StyleEditorCommandFailure?
        StyleEditorAdvancedState(
            document = document,
            failure = read.failure,
            lastImport = report?.let(::importSummary),
            lastError = importError?.summary
                ?: commandError?.message
                ?: values[5] as String?,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        StyleEditorAdvancedState(),
    )

    private fun importSummary(report: StyleEditorImportReport): String {
        val warnings = when {
            report.warnings.isEmpty() -> ""
            report.converted && report.warnings.size == 1 -> " 1 conversion warning."
            report.converted -> " ${report.warnings.size} conversion warnings."
            report.warnings.size == 1 -> " 1 unrecognized key dropped."
            else -> " ${report.warnings.size} unrecognized keys dropped."
        }
        return when {
            report.unchanged -> "“${report.styleName}” is already saved and unchanged.$warnings"
            report.savedAsCopy ->
                "Imported “${report.styleName}” as a copy; it is not active.$warnings"
            else -> "Imported “${report.styleName}”; it is not active.$warnings"
        }
    }

    private data class PickState(
        val pendingId: String?,
        val failure: StyleEditorSwitchFailure?,
        val activePointer: String?,
    )

    /**
     * The Appearance state (D-117, TODO 5d screen reset) follows the resolved
     * profile, the profile-backed token flow and `repository.changes`, so a
     * write here or an external switch repaints the three cards. The observed
     * revision is the stored document's, so the next write carries exactly what
     * the screen last saw (`style-editor.md` §1). [StyleEditorAppearanceState.canResetScreen]
     * is the screen = section (APP) reset offer (D-103): false for a built-in,
     * which is its own base, so no action can silently no-op.
     */
    val appearanceState: StateFlow<StyleEditorAppearanceState> = combine(
        listOf(
            profileStore.activeProfile,
            tokenSource.tokenFlow,
            repository.changes,
            appearancePending,
            appearanceFailure,
            appearanceScreenPending,
            appearanceScreenFailure,
        ),
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val profile = values[0] as StyleProfileState
        @Suppress("UNCHECKED_CAST")
        val tokens = values[1] as StyleTokens
        @Suppress("UNCHECKED_CAST")
        val pending = values[3] as StyleEditorAppearanceField?
        @Suppress("UNCHECKED_CAST")
        val failure = values[4] as StyleEditorAppearanceFailure?
        val screenPending = values[5] as Boolean
        @Suppress("UNCHECKED_CAST")
        val screenFailure = values[6] as StyleEditorCommandFailure?
        val active = profile as? StyleProfileState.Resolved
        val activeId = active?.document?.id
        val baseDocument = activeId
            ?.let(coordinator::derivationBaseFor)
            ?.let { baseId -> (repository.read(baseId) as? StyleReadResult.Loaded)?.document }
        StyleEditorAppearanceState(
            activeId = activeId,
            revision = activeId?.let(::observedRevision),
            colorSource = active?.document?.app?.colorSource ?: ColorSource.SYSTEM,
            seedColor = active?.document?.app?.seedColor ?: StyleApp.DEFAULT_SEED_COLOR,
            colorPalette = active?.document?.app?.colorPalette ?: ColorPalette.TONAL_SPOT,
            colorContrast = active?.document?.app?.colorContrast ?: ColorContrast.STANDARD,
            cornerScale = active?.document?.app?.cornerScale ?: CornerRoundness.DEFAULT,
            fontFamilies = active?.document?.app?.fontFamilies ?: StyleFontFamilies(),
            effectsQuality = active?.document?.app?.effects?.quality ?: QualityTier.AUTO,
            previewTokens = tokens,
            base = baseDocument?.let(::appearanceBase),
            canResetScreen = active != null && baseDocument != null &&
                active.document.app != baseDocument.app,
            pendingField = pending,
            failure = failure,
            screenPending = screenPending,
            screenFailure = screenFailure,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StyleEditorAppearanceState())

    /**
     * The Now playing area's background card (TODO 8e2). It reads the stored
     * `nowPlaying.background`, the preset it corresponds to, the stack the live
     * token flow actually resolves, the effects quality that decides which
     * presets degrade, the legibility-shield consumer value and the derivation
     * base's background the reset restores. Only `nowPlaying.background` and the
     * one legibility field whose consumer exists (8e1) are written.
     */
    val backgroundState: StateFlow<StyleEditorBackgroundState> = combine(
        listOf(
            profileStore.activeProfile,
            tokenSource.tokenFlow,
            repository.changes,
            backgroundPending,
            backgroundFailure,
        ),
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val profile = values[0] as StyleProfileState
        @Suppress("UNCHECKED_CAST")
        val tokens = values[1] as StyleTokens
        @Suppress("UNCHECKED_CAST")
        val pending = values[3] as StyleEditorBackgroundField?
        @Suppress("UNCHECKED_CAST")
        val failure = values[4] as StyleEditorBackgroundFailure?
        val active = profile as? StyleProfileState.Resolved
        val activeId = active?.document?.id
        val background = active?.document?.nowPlaying?.background
        // T8E2-002: the reset's base is the *recorded* derivation entry, never
        // `derivationBaseFor`'s default fallback. A built-in is its own base; a
        // user style with no entry has no base, so reset must ask.
        val activeOrigin = activeId
            ?.let { id -> (repository.read(id) as? StyleReadResult.Loaded)?.origin }
        val recordedBaseId = activeId?.let(coordinator::recordedDerivationBaseFor)
        val baseChoiceRequired = activeOrigin == StyleOrigin.USER && recordedBaseId == null
        val baseId = recordedBaseId
            ?: activeId?.takeIf { activeOrigin == StyleOrigin.BUILT_IN }
        val baseDocument = baseId
            ?.let { id -> (repository.read(id) as? StyleReadResult.Loaded)?.document }
        // T8R-E6: a recorded base that no longer reads (deleted built-in, damaged
        // file, a failing read) is its own state. It must neither fall back to a
        // default nor leave the card with neither a reset nor a choice.
        val recordedBaseUnreadable = recordedBaseId != null && baseDocument == null
        val baseBackground = baseDocument?.nowPlaying?.background
        StyleEditorBackgroundState(
            activeId = activeId,
            revision = activeId?.let(::observedRevision),
            background = background,
            selectedPreset = backgroundPresetFor(background),
            resolvedStack = tokens.effects.backdropStack,
            effectsQuality = active?.document?.app?.effects?.quality ?: QualityTier.AUTO,
            legibilityShield = active?.document?.app?.effects?.legibilityShield ?: true,
            baseBackground = baseBackground,
            recordedBaseId = baseId,
            baseChoiceRequired = baseChoiceRequired,
            recordedBaseUnreadable = recordedBaseUnreadable,
            resetBaseChoices = if (baseChoiceRequired || recordedBaseUnreadable) {
                builtInBaseChoices()
            } else {
                emptyList()
            },
            canResetBackground = !baseChoiceRequired && !recordedBaseUnreadable &&
                baseDocument != null &&
                background != baseDocument.nowPlaying.background,
            pendingField = pending,
            failure = failure,
        )
    }.flowOn(ioDispatcher).stateIn(viewModelScope, SharingStarted.Eagerly, StyleEditorBackgroundState())
    /**
     * One coherent view of the style the layout editor is showing (T8R-F2): the
     * id, the stored revision and the documents are read together when the
     * projection is built, so a click can never re-read a newer revision than
     * the screen displayed. Pending/failure inputs are combined after this, so a
     * toggle never repeats the file reads (T8R-F4).
     */
    private data class StyleDocumentProjection(
        val activeId: String? = null,
        val revision: StyleRevision? = null,
        val document: StyleDocument? = null,
        val baseDocument: StyleDocument? = null,
    )

    private val activeStyleProjection: StateFlow<StyleDocumentProjection> = combine(
        profileStore.activeProfile,
        repository.changes,
    ) { profile, _ ->
        val active = profile as? StyleProfileState.Resolved
        val activeId = active?.document?.id
        val revision = activeId
            ?.let { id -> (repository.read(id) as? StyleReadResult.Loaded)?.document }
            ?.let(::styleRevisionOf)
        val baseDocument = activeId
            ?.let(coordinator::derivationBaseFor)
            ?.let { baseId -> (repository.read(baseId) as? StyleReadResult.Loaded)?.document }
        StyleDocumentProjection(activeId, revision, active?.document, baseDocument)
    }.flowOn(ioDispatcher).stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        StyleDocumentProjection(),
    )

    /**
     * The Now playing layout editor (TODO 8f2): the selected composition's
     * stored blocks (visible in order, hidden in their own section), its ordered
     * button slots, the kinds still insertable, the four template slots and the
     * one typed failure. It reads the active document and its derivation base
     * through the same profile/`repository.changes` sources as the other cards,
     * so every committed write (including an Undo) repaints it and an external
     * switch never leaves a stale layout on screen. T8R-F1/F6: Reset and Hide
     * are offered only when the prospective whole player still passes the
     * shared semantic validation.
     */
    val nowPlayingState: StateFlow<StyleEditorNowPlayingState> = combine(
        activeStyleProjection,
        nowPlayingSurface,
        nowPlayingPending,
        nowPlayingFailure,
        templateInsertFailure,
    ) { projection, surface, pending, failure, templateFailure ->
        val activeId = projection.activeId
        val document = projection.document
        val baseDocument = projection.baseDocument
        val snapshot = document?.playerSnapshot(surface)
        val baseSnapshot = baseDocument?.playerSnapshot(surface)
        val baseBlocks = baseSnapshot?.blocks?.associateBy { it.kind }.orEmpty()
        val baseButtons = baseSnapshot?.buttons.orEmpty()
        val blocks = snapshot?.blocks.orEmpty()
        val rows = blocks.mapIndexed { index, block ->
            val hideCandidate = if (block.kind != NowPlayingBlockKind.CONTROLS) {
                document?.withPlayerLists(surface) { current, buttons ->
                    current.map { entry ->
                        if (entry.kind == block.kind) entry.copy(visible = false) else entry
                    } to buttons
                }
            } else {
                null
            }
            val resetCandidate = baseBlocks[block.kind]
                ?.takeIf { it != block }
                ?.let { replacement ->
                    document?.withPlayerLists(surface) { current, buttons ->
                        current.map { entry ->
                            if (entry.kind == block.kind) replacement else entry
                        } to buttons
                    }
                }
            StyleEditorBlockRow(
                kind = block.kind,
                visible = block.visible,
                canMoveUp = index > 0,
                canMoveDown = index < blocks.lastIndex,
                canHide = block.kind != NowPlayingBlockKind.CONTROLS &&
                    (hideCandidate == null || hideCandidate.nowPlayingSemanticIssues().isEmpty()),
                canReset = resetCandidate != null &&
                    resetCandidate.nowPlayingSemanticIssues().isEmpty(),
            )
        }
        val hiddenRows = rows.filterNot { it.visible }
        val buttonRows = snapshot?.buttons.orEmpty().mapIndexed { index, button ->
            val resetCandidate = baseButtons.getOrNull(index)
                ?.takeIf { it != button }
                ?.let { replacement ->
                    document?.withPlayerLists(surface) { current, buttons ->
                        current to buttons.mapIndexed { at, entry ->
                            if (at == index) replacement else entry
                        }
                    }
                }
            StyleEditorButtonRow(
                index = index,
                action = button.action,
                canReset = resetCandidate != null &&
                    resetCandidate.nowPlayingSemanticIssues().isEmpty(),
            )
        }
        // T8A-02: the compact surface has no independent fixed top bar (the
        // decoder rejects one), so the editor must not offer those slots there.
        val textSlots = snapshot?.let { player ->
            buildList {
                add(StyleEditorTextSlotRow(StyleEditorTextSlot.TEXT_TITLE, player.text.title.template))
                add(
                    StyleEditorTextSlotRow(
                        StyleEditorTextSlot.TEXT_SUBTITLE,
                        player.text.subtitle.template,
                    ),
                )
                if (surface != StyleEditorPlayerSurface.COMPACT) {
                    add(
                        StyleEditorTextSlotRow(
                            StyleEditorTextSlot.TOP_BAR_TITLE,
                            player.topBarText.title.template,
                        ),
                    )
                    add(
                        StyleEditorTextSlotRow(
                            StyleEditorTextSlot.TOP_BAR_SUBTITLE,
                            player.topBarText.subtitle.template,
                        ),
                    )
                }
            }
        }.orEmpty()
        val progress = when (surface) {
            StyleEditorPlayerSurface.COMPACT -> document?.nowPlaying?.compact?.progress
            StyleEditorPlayerSurface.EXPANDED_PORTRAIT ->
                document?.nowPlaying?.expanded?.portrait?.progress

            StyleEditorPlayerSurface.EXPANDED_LANDSCAPE ->
                document?.nowPlaying?.expanded?.landscape?.progress
        }
        val baseProgress = when (surface) {
            StyleEditorPlayerSurface.COMPACT -> baseDocument?.nowPlaying?.compact?.progress
            StyleEditorPlayerSurface.EXPANDED_PORTRAIT ->
                baseDocument?.nowPlaying?.expanded?.portrait?.progress

            StyleEditorPlayerSurface.EXPANDED_LANDSCAPE ->
                baseDocument?.nowPlaying?.expanded?.landscape?.progress
        }
        StyleEditorNowPlayingState(
            activeId = activeId,
            revision = projection.revision,
            surface = surface,
            blocks = rows.filter { it.visible },
            hiddenBlocks = hiddenRows,
            buttons = buttonRows,
            // T8A-03: compact has no secondary action row, so QUEUE/LYRICS are
            // never offered there (the decoder rejects them too).
            insertableKinds = NowPlayingBlockKind.entries.filter { kind ->
                blocks.none { it.kind == kind } &&
                    !(surface == StyleEditorPlayerSurface.COMPACT &&
                        (kind == NowPlayingBlockKind.QUEUE || kind == NowPlayingBlockKind.LYRICS))
            },
            textSlots = textSlots,
            pending = pending,
            failure = failure ?: templateFailure,
            canResetScreen = document != null && baseDocument != null &&
                document.nowPlaying != baseDocument.nowPlaying,
            showRemainingTime = progress?.showRemainingTime ?: false,
            canResetShowRemainingTime = surface != StyleEditorPlayerSurface.COMPACT &&
                activeId != null && progress != null && baseProgress != null &&
                progress.showRemainingTime != baseProgress.showRemainingTime,
            seekBackSeconds = document?.nowPlaying?.compact?.seek?.backSeconds ?: 10,
            seekForwardSeconds = document?.nowPlaying?.compact?.seek?.forwardSeconds ?: 10,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StyleEditorNowPlayingState())

    /**
     * The Compact player card state (`style-editor.md` §Compact player). It reads
     * the compact chrome through the same projection and derivation base as the
     * Now playing card, so every committed write and external switch repaint it.
     */
    val compactState: StateFlow<StyleEditorCompactState> = combine(
        activeStyleProjection,
        nowPlayingSurface,
        compactPending,
        compactFailure,
    ) { projection, surface, pending, failure ->
        val compact = projection.document?.nowPlaying?.compact
        val base = projection.baseDocument?.nowPlaying?.compact
        StyleEditorCompactState(
            activeId = projection.activeId,
            revision = projection.revision,
            surface = surface,
            geometry = compact?.geometry ?: StyleCompactGeometry(),
            thumbnail = compact?.thumbnail ?: StyleThumbnail(),
            seek = compact?.seek ?: StyleSeek(),
            buttonColor = compact?.buttonColor,
            progressColor = compact?.progress?.color,
            progressInvertColors = compact?.progress?.invertColors ?: false,
            base = base?.let {
                StyleEditorCompactBase(
                    geometry = it.geometry,
                    thumbnail = it.thumbnail,
                    seek = it.seek,
                    buttonColor = it.buttonColor,
                    progressColor = it.progress.color,
                    progressInvertColors = it.progress.invertColors,
                )
            },
            pendingField = pending,
            failure = failure,
            capabilities = CompactPlayerCapabilities(),
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StyleEditorCompactState())

    /**
     * The Home area's editor (TODO 7c): the stored `home.sections` order split
     * into the rows the screen renders and the Hidden rows section. It follows
     * the same profile/`repository.changes` projection as the other cards, so a
     * committed reorder or hide repaints this screen and the live Home feed
     * together, and an external switch never leaves a stale order on screen.
     */
    val homeState: StateFlow<StyleEditorHomeState> = combine(
        activeStyleProjection,
        homePending,
        homeFailure,
    ) { projection, pending, failure ->
        val sections = projection.document
            ?.let { resolveHomeLayout(it.home).sections }
            .orEmpty()
        val rows = sections.mapIndexed { index, entry ->
            StyleEditorHomeRow(
                section = entry.section,
                visible = entry.visible,
                canMoveUp = index > 0 && sections[index - 1].visible,
                canMoveDown = index < sections.lastIndex && sections[index + 1].visible,
            )
        }
        StyleEditorHomeState(
            activeId = projection.activeId,
            revision = projection.revision,
            rows = rows.filter { it.visible },
            hiddenRows = rows.filterNot { it.visible },
            pending = pending,
            failure = failure,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StyleEditorHomeState())

    /**
     * The Library area's editor (TODO 7c): one row per rendered list with its
     * stored portrait/landscape column pair. Songs is absent by construction
     * (D-102/F-20). The same `repository.changes` projection the Library screens
     * read through `tokens.library` means a committed step applies live.
     */
    val libraryState: StateFlow<StyleEditorLibraryState> = combine(
        activeStyleProjection,
        libraryPending,
        libraryFailure,
    ) { projection, pending, failure ->
        val pages = projection.document?.pages
        val basePages = projection.baseDocument?.pages
        val rows = pages?.let { resolved ->
            StyleEditorLibraryLists.map { list ->
                StyleEditorLibraryRow(
                    list = list,
                    portraitColumns = resolved.columnsFor(list, isLandscape = false),
                    landscapeColumns = resolved.columnsFor(list, isLandscape = true),
                )
            }
        }.orEmpty()
        val spacingRows = pages?.let { resolved ->
            StyleEditorLibrarySpacingLists.map { list ->
                StyleEditorLibrarySpacingRow(
                    list = list,
                    portraitSpacing = resolved.spacingFor(list, isLandscape = false),
                    landscapeSpacing = resolved.spacingFor(list, isLandscape = true),
                )
            }
        }.orEmpty()
        StyleEditorLibraryState(
            activeId = projection.activeId,
            revision = projection.revision,
            rows = rows,
            spacingRows = spacingRows,
            headerThumbnails = pages?.headerThumbnails ?: StylePages().headerThumbnails,
            collapsed = pages?.collapsed ?: StylePages().collapsed,
            showItemCount = pages?.chrome?.showItemCount ?: true,
            songInfo = pages?.metadata?.songInfo.orEmpty(),
            pages = pages ?: StylePages(),
            base = basePages,
            pending = pending,
            failure = failure,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StyleEditorLibraryState())

    private data class NavigationUiState(
        val pending: Boolean,
        val failure: StyleEditorCommandFailure?,
        val warningDialog: Boolean,
        val inlineWarning: Boolean,
        val warningSuppressed: Boolean,
    )

    private val navigationUiState = combine(
        navigationPending,
        navigationFailure,
        hideSettingsWarningDialog,
        hideSettingsInlineWarning,
        navigationWarningPreferences.hideSettingsWarningSuppressed,
    ) { pending, failure, dialog, inline, suppressed ->
        NavigationUiState(pending, failure, dialog, inline, suppressed)
    }

    /**
     * The Navigation area state: the stored tab order split into rows and
     * hidden rows, chrome controls and base values, and the Hide Settings
     * blocking warning. Committed writes repaint it with the live shell.
     */
    val navigationState: StateFlow<StyleEditorNavigationState> = combine(
        activeStyleProjection,
        navigationUiState,
    ) { projection, ui ->
        val navigation = projection.document?.navigation ?: StyleNavigation()
        val rows = navigationTabRows(navigation)
        StyleEditorNavigationState(
            activeId = projection.activeId,
            revision = projection.revision,
            navigation = navigation,
            baseNavigation = projection.baseDocument?.navigation,
            rows = rows.filter { it.visible },
            hiddenRows = rows.filterNot { it.visible },
            hideSettingsWarningVisible = ui.warningDialog,
            hideSettingsInlineWarning = ui.inlineWarning,
            hideSettingsWarningSuppressed = ui.warningSuppressed,
            pending = ui.pending,
            failure = ui.failure,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StyleEditorNavigationState())

    private data class DialogState(
        val confirmTarget: StyleEditorConfirmTarget?,
        val rawExport: StyleEditorRawExport?,
        val deletedActiveStyle: Boolean,
    )

    private data class LifecycleState(
        val pendingId: String?,
        val failure: StyleEditorCommandFailure?,
        val renameTargetId: String?,
        val renameDraft: String,
        val confirmTarget: StyleEditorConfirmTarget?,
        val rawExport: StyleEditorRawExport?,
        val deletedActiveStyle: Boolean,
    )

    /**
     * Applies [id] through the one mutation boundary (D-108/D-114 Q5). A success
     * repaints the preview and the app theme through the existing profile flow —
     * no restart, no manual refresh. A refusal or pointer failure is kept as a
     * typed failure and the active marker stays where the store still points.
     */
    fun pick(id: String) = pick(id, null)

    private fun pick(id: String, onResult: ((StyleMutationResult) -> Unit)?) {
        if (pendingStyleId.value != null) return
        // A damaged file never becomes a pickable style (D-97/F-41); an id that
        // is not listed still reaches the coordinator so its refusal stays typed.
        val entry = stylesState.value.entries.firstOrNull { it.id == id }
        if (entry?.kind == StyleEditorEntryKind.DAMAGED) return
        pendingStyleId.value = id
        switchFailure.value = null
        viewModelScope.launch {
            val result = coordinator.switch(id)
            switchFailure.value = switchFailure(id, result)
            if (result is StyleMutationResult.Switched) {
                deletedActiveStyle.value = false
                // D-118 Q17: a pick switches the session's style, so the Undo
                // stack of the previous style is dropped here, not just by the
                // activeId watcher.
                session.clear()
            }
            pendingStyleId.value = null
            onResult?.invoke(result)
        }
    }

    /**
     * D-97: opens the delete confirmation for a user style. A built-in row has no
     * affordance and no command; the confirmation copy states the deletion is
     * permanent.
     */
    fun beginDelete(id: String) {
        val entry = stylesState.value.entries.firstOrNull { it.id == id } ?: return
        if (entry.kind == StyleEditorEntryKind.VALID && entry.origin != StyleOrigin.USER) return
        commandFailure.value = null
        rawExport.value = null
        confirmTarget.value = StyleEditorConfirmTarget(
            styleId = id,
            styleName = entry.name,
            action = if (entry.kind == StyleEditorEntryKind.DAMAGED) {
                StyleEditorConfirmAction.RECOVERY_DELETE
            } else {
                StyleEditorConfirmAction.DELETE
            },
        )
    }

    /** D-97: reset-to-default confirmation for a damaged row only. */
    fun beginResetDamaged(id: String) {
        val entry = stylesState.value.entries.firstOrNull { it.id == id } ?: return
        if (entry.kind != StyleEditorEntryKind.DAMAGED) return
        commandFailure.value = null
        rawExport.value = null
        confirmTarget.value = StyleEditorConfirmTarget(
            styleId = id,
            styleName = entry.name,
            action = StyleEditorConfirmAction.RESET_TO_DEFAULT,
        )
    }

    fun cancelConfirm() {
        confirmTarget.value = null
        commandFailure.value = null
    }

    /**
     * Runs the confirmed permanent action through the committed command seam:
     * exactly one ordinary delete, recovery delete or reset-to-default. A
     * failure keeps the dialog open with the typed reason and changes nothing it
     * should not; only a success closes it. Ownership and file removal are the
     * coordinator's deletion-time snapshot and outcome — never the resolved
     * profile, which falls back to the default for a damaged or deleted
     * selection, and never a repository read, which falls back to a built-in
     * shadow — so deleting the style the pointer named ends the session on it
     * and shows the notice, including when the pointer write itself failed after
     * the file was removed (a file-removed `Partial`): the stack is dropped, the
     * failure stays visible.
     */
    fun confirm() {
        val target = confirmTarget.value ?: return
        if (pendingCommandId.value != null) return
        pendingCommandId.value = target.styleId
        commandFailure.value = null
        viewModelScope.launch {
            val kind = when (target.action) {
                StyleEditorConfirmAction.DELETE -> StyleEditorCommandKind.DELETE
                StyleEditorConfirmAction.RECOVERY_DELETE -> StyleEditorCommandKind.RECOVERY_DELETE
                StyleEditorConfirmAction.RESET_TO_DEFAULT -> StyleEditorCommandKind.RECOVERY_RESET
            }
            val result = when (target.action) {
                StyleEditorConfirmAction.DELETE -> commands.delete(target.styleId)
                StyleEditorConfirmAction.RECOVERY_DELETE -> commands.deleteDamaged(target.styleId)
                StyleEditorConfirmAction.RESET_TO_DEFAULT ->
                    commands.resetDamagedToDefault(target.styleId)
            }
            val failure = result.commandFailure(kind, target.styleId)
            commandFailure.value = failure
            // Ownership and removal come from the coordinator's deletion-time
            // snapshot (D-113), never from a second read racing the mutation:
            // a file removed from under a built-in id still counts as removed,
            // and a pointer that moved before the snapshot is not reported as
            // an active deletion.
            val fileRemoved = when (result) {
                is StyleMutationResult.Deleted -> true
                is StyleMutationResult.Partial -> result.fileRemoved
                else -> false
            }
            val wasActive = when (result) {
                is StyleMutationResult.Deleted -> result.wasActive
                is StyleMutationResult.Partial -> result.wasActive
                else -> false
            }
            if (fileRemoved && wasActive) {
                deletedActiveStyle.value = true
                // D-118 Q17: deleting the active style ends the session on it;
                // the stack is dropped (the activeId watcher also fires).
                session.clear()
            }
            if (failure == null) confirmTarget.value = null
            pendingCommandId.value = null
        }
    }

    /**
     * D-97/F-41 support export: hands the damaged file's exact stored bytes to
     * the caller. No decoding, migration or normalization happens, and the file
     * is not modified.
     */
    fun exportRaw(id: String) {
        if (pendingCommandId.value != null) return
        val entry = stylesState.value.entries.firstOrNull { it.id == id } ?: return
        if (entry.kind != StyleEditorEntryKind.DAMAGED) return
        pendingCommandId.value = id
        commandFailure.value = null
        viewModelScope.launch {
            when (val raw = commands.exportRaw(id)) {
                is StyleRawResult.Loaded -> rawExport.value =
                    StyleEditorRawExport(id, "$id${StyleRepository.FILE_SUFFIX}", raw.bytes)

                is StyleRawResult.NotFound -> commandFailure.value = StyleEditorCommandFailure(
                    StyleEditorCommandKind.RECOVERY_EXPORT,
                    id,
                    "the style file does not exist",
                )

                is StyleRawResult.Unreadable -> commandFailure.value = StyleEditorCommandFailure(
                    StyleEditorCommandKind.RECOVERY_EXPORT,
                    id,
                    raw.detail,
                )

                is StyleRawResult.InvalidId -> commandFailure.value = StyleEditorCommandFailure(
                    StyleEditorCommandKind.RECOVERY_EXPORT,
                    id,
                    "invalid style id '$id'",
                )
            }
            pendingCommandId.value = null
        }
    }

    fun dismissRawExport() {
        rawExport.value = null
    }

    /**
     * TODO 5e import: one bounded read through the import service. A success is
     * a transient report naming the saved style; a failure is Q19's one plain
     * line plus its path-qualified messages. Neither path activates the style
     * (Q18) — the report's Use action is the only activation offer.
     */
    fun importStyle(source: StyleImportSource) {
        if (importBusy.value) return
        importBusy.value = true
        importReport.value = null
        importFailure.value = null
        importUseFailure.value = null
        exportMessage.value = null
        exportFailure.value = null
        viewModelScope.launch {
            try {
                when (val result = importService.import(source)) {
                    is StyleImportResult.Imported -> importReport.value = StyleEditorImportReport(
                        styleId = result.styleId,
                        styleName = result.styleName,
                        converted = result.origin == StyleImportOrigin.CONVERTED,
                        savedAsCopy = result.savedAsCopy,
                        unchanged = result.unchanged,
                        derivationRecorded = result.derivationRecorded,
                        warnings = result.warnings.map { it.message },
                    )

                    is StyleImportResult.Rejected -> importFailure.value =
                        StyleEditorImportFailure(result.summary, result.issues.map { it.message })
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                importFailure.value = StyleEditorImportFailure(
                    summary = failure.message ?: "the file could not be imported",
                    messages = emptyList(),
                )
            }
            importBusy.value = false
        }
    }

    /**
     * Q18: Use goes through the ordinary pick path — the same coordinator
     * `switch` a Styles row issues, with the same session/Undo handling — and
     * closes the report only when the style really became active. A refused or
     * failed switch stays visible instead of looking applied.
     */
    fun useImportedStyle() {
        val report = importReport.value ?: return
        if (importBusy.value) return
        importUseFailure.value = null
        pick(report.styleId) { result ->
            if (result is StyleMutationResult.Switched) {
                importReport.value = null
                importUseFailure.value = null
            } else {
                importUseFailure.value =
                    switchFailure.value?.message ?: "the style could not be applied"
            }
        }
    }

    fun dismissImportReport() {
        importReport.value = null
        importUseFailure.value = null
    }

    fun dismissImportFailure() {
        importFailure.value = null
    }

    fun dismissExportNotice() {
        exportMessage.value = null
        exportFailure.value = null
    }

    /**
     * TODO 5e export to the SAF document the user created. The sink is opened
     * only after the export text exists, so a style that cannot be read writes
     * nothing; `StyleWriter` output means the file is the canonical document.
     */
    fun saveStyleExport(sink: BackupDocumentSink) {
        if (exportBusy.value) return
        val styleId = importExportState.value.activeStyleId ?: return
        exportBusy.value = true
        exportMessage.value = null
        exportFailure.value = null
        viewModelScope.launch {
            when (val export = coordinator.exportNormalized(styleId)) {
                is StyleExportResult.Exported -> {
                    try {
                        withContext(ioDispatcher) {
                            sink.open().use { output ->
                                output.write(export.text.toByteArray(Charsets.UTF_8))
                                output.flush()
                            }
                        }
                        exportMessage.value = export.fileName
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (failure: Exception) {
                        exportFailure.value = failure.message ?: "the file could not be written"
                    }
                }

                else -> exportFailure.value = exportFailureFor(export, styleId)
            }
            exportBusy.value = false
        }
    }

    /**
     * TODO 5e share: hands the normalized text out so the host builds the
     * `ACTION_SEND` intent. The editor writes no file for a share (Q20); it
     * publishes the bytes to the host's in-memory stream source.
     */
    fun shareStyleExport(onReady: (StyleEditorExport) -> Unit) {
        if (exportBusy.value) return
        val styleId = importExportState.value.activeStyleId ?: return
        exportBusy.value = true
        exportMessage.value = null
        exportFailure.value = null
        viewModelScope.launch {
            when (val export = coordinator.exportNormalized(styleId)) {
                is StyleExportResult.Exported -> onReady(
                    StyleEditorExport(
                        styleId = export.id,
                        styleName = export.name,
                        fileName = export.fileName,
                        text = export.text,
                    ),
                )

                else -> exportFailure.value = exportFailureFor(export, styleId)
            }
            exportBusy.value = false
        }
    }

    private fun exportFailureFor(result: StyleExportResult, styleId: String): String = when (result) {
        is StyleExportResult.Rejected -> result.firstMessage
        is StyleExportResult.NotFound -> "the style is no longer available"
        is StyleExportResult.Unreadable -> result.detail
        is StyleExportResult.InvalidId -> "invalid style id '$styleId'"
        is StyleExportResult.Exported -> "the style could not be exported"
    }

    /**
     * TODO 6a Colour source: writes only `app.colorSource` (`system` | `seed`)
     * through the one committed edit seam. The value is the document's stored
     * choice; no screen reads a colour enum to paint (the resolver derives).
     */
    fun setColorSource(value: ColorSource) {
        commitAppearance(
            field = StyleEditorAppearanceField.COLOR_SOURCE,
            unchanged = appearanceState.value.colorSource == value,
        ) { document ->
            document.copy(app = document.app.copy(colorSource = value))
        }
    }

    /**
     * TODO 6a/Q12: the hex field is the only free-entry seed path. The seed is
     * validated against the document grammar before any write; an invalid value
     * is refused path-qualified at `app.seedColor` with no write and no Undo
     * entry, and the typed failure is surfaced like every other Appearance
     * failure. A valid value is one `commitEdit` of `app.seedColor` only.
     */
    fun setSeedColor(text: String) {
        if (appearancePending.value != null) return
        val trimmed = text.trim()
        if (ColorSeed.parse(trimmed) == null) {
            val id = appearanceState.value.activeId ?: return
            appearanceFailure.value = StyleEditorAppearanceFailure(
                StyleEditorAppearanceField.SEED_COLOR,
                StyleEditorAppearanceFailureKind.REJECTED,
                id,
                "app.seedColor: expected a #RRGGBB or #AARRGGBB colour, got '$trimmed'",
            )
            return
        }
        commitAppearance(
            field = StyleEditorAppearanceField.SEED_COLOR,
            unchanged = appearanceState.value.seedColor.equals(trimmed, ignoreCase = true),
        ) { document ->
            document.copy(app = document.app.copy(seedColor = trimmed))
        }
    }

    /** TODO 6a Colour card: writes only `app.colorPalette`. */
    fun setColorPalette(value: ColorPalette) {
        commitAppearance(
            field = StyleEditorAppearanceField.COLOR_PALETTE,
            unchanged = appearanceState.value.colorPalette == value,
        ) { document ->
            document.copy(app = document.app.copy(colorPalette = value))
        }
    }

    /** TODO 6a Colour card: writes only `app.colorContrast`. */
    fun setColorContrast(value: ColorContrast) {
        commitAppearance(
            field = StyleEditorAppearanceField.COLOR_CONTRAST,
            unchanged = appearanceState.value.colorContrast == value,
        ) { document ->
            document.copy(app = document.app.copy(colorContrast = value))
        }
    }

    /** D-117 Shape: writes only `app.cornerScale` through the committed edit seam. */
    fun setCornerScale(value: CornerRoundness) {
        commitAppearance(
            field = StyleEditorAppearanceField.CORNER_SCALE,
            unchanged = appearanceState.value.cornerScale == value,
        ) { document ->
            document.copy(app = document.app.copy(cornerScale = value))
        }
    }

    /**
     * D-117 Text: writes only the chosen D-87 role inside `app.fontFamilies`;
     * the other roles (including lyrics) and every other field are preserved by
     * the transform. `null` is the catalog's System default.
     */
    fun setFontFamily(role: StyleEditorFontRole, ref: String?) {
        val state = appearanceState.value
        commitAppearance(
            field = state.fieldForFontRole(role),
            unchanged = state.currentFontFamily(role) == ref,
        ) { document ->
            val current = document.app.fontFamilies
            val next = when (role) {
                StyleEditorFontRole.TITLE -> current.copy(title = ref)
                StyleEditorFontRole.BODY -> current.copy(body = ref)
                StyleEditorFontRole.NAV -> current.copy(nav = ref)
            }
            document.copy(app = document.app.copy(fontFamilies = next))
        }
    }

    /** D-117 Effects: writes only `app.effects.quality` (F-11). */
    fun setEffectsQuality(value: QualityTier) {
        commitAppearance(
            field = StyleEditorAppearanceField.EFFECTS_QUALITY,
            unchanged = appearanceState.value.effectsQuality == value,
        ) { document ->
            document.copy(
                app = document.app.copy(effects = document.app.effects.copy(quality = value)),
            )
        }
    }

    /**
     * D-103 field-level reset: one coordinator `reset` with the field's document
     * path restores only that field's merged base value. It is offered only when
     * the value differs from the base, so a built-in (which is its own base) can
     * never create a copy or an empty write here. Undo remains TODO 5d.
     */
    fun resetAppearanceField(field: StyleEditorAppearanceField) {
        if (appearancePending.value == field) return
        val state = appearanceState.value
        if (!state.canReset(field)) return
        val id = state.activeId ?: return
        val revision = state.revision
        if (revision == null) {
            appearanceFailure.value = StyleEditorAppearanceFailure(
                field,
                StyleEditorAppearanceFailureKind.FAILED,
                id,
                "the style could not be read",
            )
            return
        }
        appearancePending.value = field
        appearanceFailure.value = null
        viewModelScope.launch {
            val result = commands.reset(StyleEditTarget(id, revision), StyleResetScope.Field(field.path))
            appearanceFailure.value = result.appearanceFailure(field, id)
            if (appearancePending.value == field) appearancePending.value = null
        }
    }

    /**
     * One committed Appearance change: exactly one `commitEdit` (one `update`, or
     * the D-116 Q6 auto-copy then one `update` for a built-in) carrying the
     * revision the screen observed. An unchanged selection performs no write.
     */
    private fun commitAppearance(
        field: StyleEditorAppearanceField,
        unchanged: Boolean,
        transform: (StyleDocument) -> StyleDocument,
    ) {
        // Per-field guard: two different fields may commit concurrently; the
        // commands layer serializes the writes and retargets built-in edits.
        if (unchanged || appearancePending.value == field) return
        val state = appearanceState.value
        val id = state.activeId ?: return
        val revision = state.revision
        if (revision == null) {
            appearanceFailure.value = StyleEditorAppearanceFailure(
                field,
                StyleEditorAppearanceFailureKind.FAILED,
                id,
                "the style could not be read",
            )
            return
        }
        appearancePending.value = field
        appearanceFailure.value = null
        viewModelScope.launch {
            val result = commands.commitEdit(StyleEditTarget(id, revision), transform)
            appearanceFailure.value = result.appearanceFailure(field, id)
            if (appearancePending.value == field) appearancePending.value = null
        }
    }

    /**
     * TODO 8e2: one committed background-card write. It is exactly one
     * `commitEdit` (one `update`, or the D-116 Q6 auto-copy then one `update`
     * for a built-in) carrying the revision the card observed; an unchanged
     * selection performs no write.
     */
    fun setBackgroundPreset(preset: StyleEditorBackgroundPreset) {
        val state = backgroundState.value
        commitBackground(
            field = StyleEditorBackgroundField.PRESET,
            unchanged = state.selectedPreset == preset,
        ) { document ->
            document.copy(nowPlaying = document.nowPlaying.copy(background = preset.document()))
        }
    }

    /**
     * The one legibility control with a production consumer: `BackdropSurface`
     * passes `effects.backdropLegibilityShield` into 8e1's art-only scrim. It
     * writes only `app.effects.legibilityShield`.
     */
    fun setLegibilityShield(enabled: Boolean) {
        val state = backgroundState.value
        commitBackground(
            field = StyleEditorBackgroundField.LEGIBILITY_SHIELD,
            unchanged = state.legibilityShield == enabled,
        ) { document ->
            document.copy(
                app = document.app.copy(
                    effects = document.app.effects.copy(legibilityShield = enabled),
                ),
            )
        }
    }

    /**
     * Restores the derivation base's `nowPlaying.background` (the default stack
     * for every shipped built-in) as one committed write. It is offered only
     * when the stored background differs from that base, so reset can never be
     * a silent no-op.
     */
    fun resetBackground() {
        if (backgroundResetInFlight || backgroundPending.value != null) return
        val state = backgroundState.value
        val baseId = state.recordedBaseId ?: return
        if (!state.canResetBackground) return
        if (state.baseChoiceRequired) return
        restoreBackgroundFrom(baseId, state.revision, state.activeId)
    }

    /**
     * T8E2-002/T8R-E6: the explicit base choice for a user style whose derivation
     * metadata is missing or whose recorded base can no longer be read. It
     * restores the chosen built-in's background without inventing a base and
     * without rewriting the recorded entry; a choice equal to the stored
     * background performs no write (T8R-E5).
     */
    fun resetBackgroundTo(baseId: String) {
        if (backgroundResetInFlight || backgroundPending.value != null) return
        val state = backgroundState.value
        if (state.resetBaseChoices.none { it.id == baseId }) return
        restoreBackgroundFrom(baseId, state.revision, state.activeId)
    }

    private fun restoreBackgroundFrom(
        baseId: String,
        revision: StyleRevision?,
        activeId: String?,
    ) {
        val id = activeId ?: return
        if (revision == null) {
            backgroundFailure.value = StyleEditorBackgroundFailure(
                StyleEditorBackgroundField.RESET,
                StyleEditorAppearanceFailureKind.FAILED,
                id,
                "the style could not be read",
            )
            return
        }
        // T8R-E5: whether a write is needed depends on the document the command
        // will transform, so the decision is made after an off-Main read and the
        // pending field is raised only for a write that will actually happen.
        if (backgroundResetInFlight) return
        backgroundResetInFlight = true
        backgroundFailure.value = null
        viewModelScope.launch {
            try {
                val baseDocument = withContext(ioDispatcher) {
                    (repository.read(baseId) as? StyleReadResult.Loaded)?.document
                }
                if (baseDocument == null) {
                    backgroundFailure.value = StyleEditorBackgroundFailure(
                        StyleEditorBackgroundField.RESET,
                        StyleEditorAppearanceFailureKind.FAILED,
                        id,
                        "the base style '$baseId' could not be read",
                    )
                    return@launch
                }
                val baseBackground = baseDocument.nowPlaying.background
                val current = withContext(ioDispatcher) {
                    (repository.read(id) as? StyleReadResult.Loaded)?.document
                }
                if (current != null && current.nowPlaying.background == baseBackground) {
                    // The explicit base already describes the stored background:
                    // the same contract as `setBackgroundPreset`'s unchanged path
                    // — no rewrite, no Undo entry, no visible change.
                    return@launch
                }
                backgroundPending.value = StyleEditorBackgroundField.RESET
                val result = withContext(ioDispatcher) {
                    commands.commitEdit(StyleEditTarget(id, revision)) { document ->
                        document.copy(
                            nowPlaying = document.nowPlaying.copy(background = baseBackground),
                        )
                    }
                }
                backgroundFailure.value =
                    result.backgroundFailure(StyleEditorBackgroundField.RESET, id)
            } finally {
                if (backgroundPending.value == StyleEditorBackgroundField.RESET) {
                    backgroundPending.value = null
                }
                backgroundResetInFlight = false
            }
        }
    }

    /** The shipped built-ins offered when a user style has no recorded base. */
    private fun builtInBaseChoices(): List<StyleEditorResetBaseChoice> =
        repository.listing()
            .filterIsInstance<StyleListEntry.Valid>()
            .filter { it.origin == StyleOrigin.BUILT_IN }
            .map { StyleEditorResetBaseChoice(id = it.id, name = it.name) }

    private fun commitBackground(
        field: StyleEditorBackgroundField,
        unchanged: Boolean,
        transform: (StyleDocument) -> StyleDocument,
    ) {
        if (unchanged || backgroundPending.value == field) return
        val state = backgroundState.value
        val id = state.activeId ?: return
        val revision = state.revision
        if (revision == null) {
            backgroundFailure.value = StyleEditorBackgroundFailure(
                field,
                StyleEditorAppearanceFailureKind.FAILED,
                id,
                "the style could not be read",
            )
            return
        }
        backgroundPending.value = field
        backgroundFailure.value = null
        viewModelScope.launch {
            // T8E2-003: the command chain reads, writes, flushes and fsyncs.
            val result = withContext(ioDispatcher) {
                commands.commitEdit(StyleEditTarget(id, revision), transform)
            }
            backgroundFailure.value = result.backgroundFailure(field, id)
            if (backgroundPending.value == field) backgroundPending.value = null
        }
    }

    private fun StyleMutationResult.backgroundFailure(
        field: StyleEditorBackgroundField,
        id: String,
    ): StyleEditorBackgroundFailure? = when (this) {
        is StyleMutationResult.Saved,
        is StyleMutationResult.Deleted,
        is StyleMutationResult.Switched,
        -> null

        is StyleMutationResult.Rejected -> StyleEditorBackgroundFailure(
            field,
            StyleEditorAppearanceFailureKind.REJECTED,
            id,
            firstMessage,
        )

        is StyleMutationResult.StaleStyle -> StyleEditorBackgroundFailure(
            field,
            StyleEditorAppearanceFailureKind.STALE,
            id,
            "the style changed before the change was applied",
        )

        is StyleMutationResult.NotFound -> StyleEditorBackgroundFailure(
            field,
            StyleEditorAppearanceFailureKind.NOT_FOUND,
            id,
            "the style is no longer available",
        )

        is StyleMutationResult.Failed -> StyleEditorBackgroundFailure(
            field,
            StyleEditorAppearanceFailureKind.FAILED,
            id,
            detail,
        )

        is StyleMutationResult.Partial -> StyleEditorBackgroundFailure(
            field,
            StyleEditorAppearanceFailureKind.PARTIAL,
            id,
            detail,
        )
    }

    private fun observedRevision(id: String): StyleRevision? =
        (repository.read(id) as? StyleReadResult.Loaded)?.document?.let(::styleRevisionOf)

    private fun appearanceBase(base: StyleDocument): StyleEditorAppearanceBase =
        StyleEditorAppearanceBase(
            colorSource = base.app.colorSource,
            seedColor = base.app.seedColor,
            colorPalette = base.app.colorPalette,
            colorContrast = base.app.colorContrast,
            cornerScale = base.app.cornerScale,
            fontFamilies = base.app.fontFamilies,
            effectsQuality = base.app.effects.quality,
        )

    /**
     * D-118 Q15: Reset all is offered only for a user style whose content
     * actually differs from its resolved derivation base, so the action can
     * never be a silent no-op; a built-in is its own base and is refused by
     * the coordinator anyway.
     */
    private fun canResetAll(id: String): Boolean {
        val loaded = repository.read(id) as? StyleReadResult.Loaded ?: return false
        if (loaded.origin != StyleOrigin.USER) return false
        val baseId = coordinator.derivationBaseFor(id) ?: return false
        val base = (repository.read(baseId) as? StyleReadResult.Loaded)?.document ?: return false
        val document = loaded.document
        return document.app != base.app ||
            document.home != base.home ||
            document.pages != base.pages ||
            document.nowPlaying != base.nowPlaying
    }

    private fun StyleMutationResult.appearanceFailure(
        field: StyleEditorAppearanceField,
        id: String,
    ): StyleEditorAppearanceFailure? = when (this) {
        is StyleMutationResult.Saved,
        is StyleMutationResult.Deleted,
        is StyleMutationResult.Switched,
        -> null

        is StyleMutationResult.Rejected -> StyleEditorAppearanceFailure(
            field,
            StyleEditorAppearanceFailureKind.REJECTED,
            id,
            firstMessage,
        )

        is StyleMutationResult.StaleStyle -> StyleEditorAppearanceFailure(
            field,
            StyleEditorAppearanceFailureKind.STALE,
            id,
            "the style changed before the change was applied",
        )

        is StyleMutationResult.NotFound -> StyleEditorAppearanceFailure(
            field,
            StyleEditorAppearanceFailureKind.NOT_FOUND,
            id,
            "the style is no longer available",
        )

        is StyleMutationResult.Failed -> StyleEditorAppearanceFailure(
            field,
            StyleEditorAppearanceFailureKind.FAILED,
            id,
            detail,
        )

        is StyleMutationResult.Partial -> StyleEditorAppearanceFailure(
            field,
            StyleEditorAppearanceFailureKind.PARTIAL,
            id,
            detail,
        )
    }

    /**
     * D-116 Q7: copies [id] into a fresh style through the command seam without
     * switching. The list re-lists from `repository.changes`; a typed failure
     * leaves the active style and preview exactly where they were.
     */
    fun duplicate(id: String) {
        if (pendingCommandId.value != null) return
        pendingCommandId.value = id
        commandFailure.value = null
        viewModelScope.launch {
            val result = commands.duplicate(id)
            commandFailure.value = result.commandFailure(StyleEditorCommandKind.DUPLICATE, id)
            pendingCommandId.value = null
        }
    }

    /** Opens the rename dialog for a user style only; a built-in has no rename affordance. */
    fun beginRename(id: String) {
        val entry = stylesState.value.entries.firstOrNull { it.id == id } ?: return
        if (entry.origin != StyleOrigin.USER) return
        commandFailure.value = null
        renameDraft.value = entry.name
        renameTargetId.value = id
    }

    fun updateRenameDraft(name: String) {
        renameDraft.value = name
    }

    fun cancelRename() {
        renameTargetId.value = null
        renameDraft.value = ""
        commandFailure.value = null
    }

    /**
     * D-116 Q8: renames with the revision read when the command is confirmed.
     * A refusal keeps the dialog open with the typed reason and changes no name.
     */
    fun confirmRename() {
        val id = renameTargetId.value ?: return
        if (pendingCommandId.value != null) return
        pendingCommandId.value = id
        commandFailure.value = null
        viewModelScope.launch {
            val document = (repository.read(id) as? StyleReadResult.Loaded)?.document
            val revision = document?.let(::styleRevisionOf)
            val result = if (revision == null) {
                StyleMutationResult.Failed(id, "the style could not be read")
            } else {
                commands.rename(StyleEditTarget(id, revision), renameDraft.value)
            }
            val failure = result.commandFailure(StyleEditorCommandKind.RENAME, id)
            commandFailure.value = failure
            if (failure == null) {
                renameTargetId.value = null
                renameDraft.value = ""
            }
            pendingCommandId.value = null
        }
    }

    /**
     * D-118 Q17: pops one committed write and restores its previous document
     * through the command seam (one coordinator `update`, revision-checked).
     * The hub shows "Applied · Undo" while the stack is non-empty; a `Saved`
     * pops the stack, any other result leaves it untouched and shows the
     * matching notice instead — a stale restore asks to reload or keep
     * editing, a failed one keeps the previous style applied. An empty stack
     * is a no-op the UI never offers.
     */
    fun undo() {
        if (undoPending.value) return
        if (session.peek() == null) return
        undoPending.value = true
        hubNotice.value = null
        viewModelScope.launch {
            when (val result = commands.undo()) {
                null -> Unit
                is StyleMutationResult.Saved -> hubNotice.value = null
                is StyleMutationResult.StaleStyle -> hubNotice.value = StyleEditorHubNotice(
                    StyleEditorHubNoticeKind.STALE,
                    "This style changed while you were editing. Reload it, or copy your current edit into a new style.",
                )

                is StyleMutationResult.NotFound -> hubNotice.value = StyleEditorHubNotice(
                    StyleEditorHubNoticeKind.STALE,
                    "This style changed while you were editing. Reload it, or copy your current edit into a new style.",
                )

                is StyleMutationResult.Failed -> hubNotice.value = StyleEditorHubNotice(
                    StyleEditorHubNoticeKind.FAILED,
                    if (result.isOwnershipRefusal()) {
                        "This style is no longer the active style, so nothing was undone. Switch back to it and press Undo again."
                    } else {
                        "Couldn't save this change. The previous style is still applied. Retry."
                    },
                )

                else -> hubNotice.value = StyleEditorHubNotice(
                    StyleEditorHubNoticeKind.FAILED,
                    "Couldn't save this change. The previous style is still applied. Retry.",
                )
            }
            undoPending.value = false
        }
    }

    fun dismissHubNotice() {
        hubNotice.value = null
    }

    /**
     * D-118 Q16: opens the Reset all confirmation for the active user style.
     * When the recorded derivation base exists the dialog names it; when the
     * metadata is missing the user must explicitly choose one of the listed
     * built-ins — the application default first — before anything is applied.
     * Nothing runs until [confirmResetAll].
     */
    fun beginResetAll() {
        if (resetAllPending.value) return
        val state = hubState.value
        val id = appearanceState.value.activeId ?: return
        val revision = appearanceState.value.revision ?: return
        if (!state.resetAllAvailable) return
        resetAllFailure.value = null
        val recorded = coordinator.recordedDerivationBaseFor(id)
        val options = baseOptions()
        val selected = when {
            recorded != null -> recorded
            else -> options.firstOrNull()?.id ?: return
        }
        resetAllDialog.value = StyleEditorResetAllDialog(
            styleId = id,
            revision = revision,
            styleName = state.activeStyleName ?: id,
            recordedBaseId = recorded,
            baseOptions = options,
            selectedBaseId = selected,
        )
    }

    /** The Reset all base choices: every shipped built-in, application default first (D-105). */
    private fun baseOptions(): List<StyleEditorBaseOption> {
        val defaultId = coordinator.defaultBaseId()
        val listed = repository.listing()
            .filter { it.origin == StyleOrigin.BUILT_IN }
            .map { StyleEditorBaseOption(it.id, it.name) }
        return listed.sortedWith(
            compareBy({ it.id != defaultId }, { it.name.lowercase() }),
        )
    }

    fun selectResetAllBase(baseId: String) {
        val dialog = resetAllDialog.value ?: return
        if (dialog.baseOptions.none { it.id == baseId }) return
        resetAllDialog.value = dialog.copy(selectedBaseId = baseId)
    }

    fun dismissResetAll() {
        resetAllDialog.value = null
        resetAllFailure.value = null
    }

    /**
     * D-118 Q16: applies Reset all against the confirmed base through the
     * explicit-base coordinator overload — the recorded base named in the
     * dialog, or the user's explicit choice when the entry is missing; never a
     * silent fallback. The dialog closes only on a committed write, which the
     * session records as one undoable entry; any failure keeps it open with the
     * typed reason.
     */
    fun confirmResetAll() {
        val dialog = resetAllDialog.value ?: return
        if (resetAllPending.value) return
        resetAllPending.value = true
        resetAllFailure.value = null
        hubNotice.value = null
        viewModelScope.launch {
            val result = commands.resetAll(
                StyleEditTarget(dialog.styleId, dialog.revision),
                dialog.selectedBaseId,
            )
            resetAllFailure.value = result.commandFailure(StyleEditorCommandKind.RESET_ALL, dialog.styleId)
            if (result is StyleMutationResult.Saved) {
                resetAllDialog.value = null
            }
            resetAllPending.value = false
        }
    }

    /**
     * D-103/D-118 Q15: the Appearance screen reset — screen equals section in v1,
     * so this is one `reset(Section(APP))` offered only when the section
     * differs from the base. Recorded as one undoable entry on commit.
     */
    fun resetAppearanceScreen() {
        if (appearanceScreenPending.value) return
        val state = appearanceState.value
        if (!state.canResetScreen) return
        val id = state.activeId ?: return
        val revision = state.revision
        if (revision == null) {
            appearanceScreenFailure.value = StyleEditorCommandFailure(
                StyleEditorCommandKind.RESET_SCREEN,
                id,
                "the style could not be read",
            )
            return
        }
        appearanceScreenPending.value = true
        appearanceScreenFailure.value = null
        viewModelScope.launch {
            val result = commands.reset(StyleEditTarget(id, revision), StyleResetScope.Section(StyleSection.APP))
            appearanceScreenFailure.value =
                result.commandFailure(StyleEditorCommandKind.RESET_SCREEN, id)
            appearanceScreenPending.value = false
        }
    }

    /** Selects which composition the layout editor shows; nothing is written. */
    fun selectNowPlayingSurface(surface: StyleEditorPlayerSurface) {
        nowPlayingSurface.value = surface
        nowPlayingFailure.value = null
    }

    /** Shows or hides the remaining-time label on the selected expanded surface. */
    fun setShowRemainingTime(enabled: Boolean) {
        val state = nowPlayingState.value
        if (state.surface == StyleEditorPlayerSurface.COMPACT) return
        if (state.showRemainingTime == enabled) return
        commitNowPlaying(StyleEditorCommandKind.SET_SHOW_REMAINING_TIME) { target, surface ->
            commands.setShowRemainingTime(target, surface, enabled)
        }
    }

    /** Restores the selected expanded surface's remaining-time field from the base. */
    fun resetShowRemainingTime() {
        if (nowPlayingPending.value) return
        val state = nowPlayingState.value
        val surface = state.surface
        if (surface == StyleEditorPlayerSurface.COMPACT) return
        if (!state.canResetShowRemainingTime) return
        val target = state.editTarget()
        if (target == null) {
            nowPlayingFailure.value = StyleEditorCommandFailure(
                StyleEditorCommandKind.RESET_SHOW_REMAINING_TIME,
                state.activeId ?: "",
                "the style could not be read",
            )
            return
        }
        val path = when (surface) {
            StyleEditorPlayerSurface.EXPANDED_PORTRAIT ->
                "nowPlaying.expanded.portrait.progress.showRemainingTime"

            StyleEditorPlayerSurface.EXPANDED_LANDSCAPE ->
                "nowPlaying.expanded.landscape.progress.showRemainingTime"

            StyleEditorPlayerSurface.COMPACT -> error("compact handled above")
        }
        nowPlayingPending.value = true
        nowPlayingFailure.value = null
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                commands.reset(target, StyleResetScope.Field(path))
            }
            nowPlayingFailure.value = result.commandFailure(
                StyleEditorCommandKind.RESET_SHOW_REMAINING_TIME,
                target.id,
            )
            nowPlayingPending.value = false
        }
    }

    /**
     * TODO 8f2: moves one block one step in the selected composition's stored
     * order through the committed edit seam (one write, one session Undo entry).
     */
    fun moveNowPlayingBlock(kind: NowPlayingBlockKind, offset: Int) {
        commitNowPlaying(StyleEditorCommandKind.MOVE_BLOCK) { target, surface ->
            commands.moveBlock(target, surface, kind, offset)
        }
    }

    /**
     * TODO 8f2: hides or shows one block. Hiding CONTROLS is refused by the
     * command with a typed `Rejected` before any write, so the editor can never
     * break the D-90 invariant; showing it again restores the stored entry.
     */
    fun setNowPlayingBlockVisible(kind: NowPlayingBlockKind, visible: Boolean) {
        if (nowPlayingState.value.blocks
                .plus(nowPlayingState.value.hiddenBlocks)
                .firstOrNull { it.kind == kind }
                ?.visible == visible
        ) {
            return
        }
        commitNowPlaying(StyleEditorCommandKind.SET_BLOCK_VISIBLE) { target, surface ->
            commands.setBlockVisible(target, surface, kind, visible)
        }
    }

    /** TODO 8f2: inserts one allowed block kind; duplicates are never offered. */
    fun insertNowPlayingBlock(kind: NowPlayingBlockKind) {
        commitNowPlaying(StyleEditorCommandKind.INSERT_BLOCK) { target, surface ->
            commands.insertBlock(target, surface, kind)
        }
    }

    /**
     * D-110 selected block reset: restores only the selected kind from the
     * derivation base through one committed edit; siblings keep their edits.
     */
    fun resetNowPlayingBlock(kind: NowPlayingBlockKind) {
        commitNowPlaying(StyleEditorCommandKind.RESET_BLOCK) { target, surface ->
            commands.resetSelectedEntry(
                target,
                surface,
                StyleEditorSelectedEntry.Block(kind),
            )
        }
    }

    /**
     * D-110 selected button reset: restores only the button at [index] from the
     * derivation base through one committed edit; every sibling slot is kept.
     */
    fun resetNowPlayingButton(index: Int) {
        commitNowPlaying(StyleEditorCommandKind.RESET_BUTTON) { target, surface ->
            commands.resetSelectedEntry(
                target,
                surface,
                StyleEditorSelectedEntry.Button(index),
            )
        }
    }

    /**
     * D-103/D-118 Q15: the Now playing screen reset — screen equals section in
     * v1, so this is one `reset(Section(NOW_PLAYING))` offered only when the
     * stored `nowPlaying` section differs from the derivation base, leaving every
     * APP/HOME/PAGES field untouched. Recorded as one undoable entry on commit.
     */
    fun resetNowPlayingScreen() {
        if (nowPlayingPending.value) return
        val state = nowPlayingState.value
        if (!state.canResetScreen) return
        val target = state.editTarget()
        if (target == null) {
            nowPlayingFailure.value = StyleEditorCommandFailure(
                StyleEditorCommandKind.RESET_SCREEN,
                state.activeId ?: "",
                "the style could not be read",
            )
            return
        }
        nowPlayingPending.value = true
        nowPlayingFailure.value = null
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                commands.reset(target, StyleResetScope.Section(StyleSection.NOW_PLAYING))
            }
            nowPlayingFailure.value = result.commandFailure(StyleEditorCommandKind.RESET_SCREEN, target.id)
            nowPlayingPending.value = false
        }
    }

    fun setCompactSize(size: CompactPlayerSize) {
        val state = compactState.value
        if (state.geometry.size == size) return
        commitCompact(StyleEditorCompactField.SIZE) { document ->
            document.withCompact { compact ->
                compact.copy(geometry = compact.geometry.copy(size = size))
            }
        }
    }

    fun stepCompactMargin(field: StyleEditorCompactField, offset: Int) {
        if (offset == 0) return
        val margins = compactState.value.geometry.margins
        val current = margins.marginFor(field)
        val next = current + offset * COMPACT_MARGIN_STEP_DP
        if (next !in COMPACT_MARGIN_RANGE || next == current) return
        commitCompact(field) { document ->
            document.withCompact { compact ->
                compact.copy(
                    geometry = compact.geometry.copy(
                        margins = margins.withMargin(field, next),
                    ),
                )
            }
        }
    }

    fun stepCompactCornerRadius(offset: Int) {
        if (offset == 0) return
        val current = compactState.value.geometry.cornerRadiusDp
        val next = current + offset * COMPACT_CORNER_STEP_DP
        if (next !in COMPACT_CORNER_RANGE || next == current) return
        commitCompact(StyleEditorCompactField.CORNER_RADIUS) { document ->
            document.withCompact { compact ->
                compact.copy(geometry = compact.geometry.copy(cornerRadiusDp = next))
            }
        }
    }

    fun setCompactLeftHanded(leftHanded: Boolean) {
        val state = compactState.value
        if (state.geometry.leftHanded == leftHanded) return
        commitCompact(StyleEditorCompactField.LEFT_HANDED) { document ->
            document.withCompact { compact ->
                compact.copy(geometry = compact.geometry.copy(leftHanded = leftHanded))
            }
        }
    }

    fun setCompactThumbnailShape(shape: ThumbnailShape) {
        val state = compactState.value
        if (state.thumbnail.shape == shape) return
        commitCompact(StyleEditorCompactField.THUMBNAIL_SHAPE) { document ->
            document.withCompact { compact ->
                compact.copy(thumbnail = compact.thumbnail.copy(shape = shape))
            }
        }
    }

    fun stepCompactThumbnailCorner(offset: Int) {
        if (offset == 0) return
        val current = compactState.value.thumbnail.cornerPercent
        val next = when {
            current == null -> {
                if (offset > 0) COMPACT_THUMBNAIL_CORNER_STEP
                else COMPACT_THUMBNAIL_CORNER_RANGE.start
            }

            else -> current + offset * COMPACT_THUMBNAIL_CORNER_STEP
        }
        if (next !in COMPACT_THUMBNAIL_CORNER_RANGE || next == current) return
        commitCompact(StyleEditorCompactField.THUMBNAIL_CORNER) { document ->
            document.withCompact { compact ->
                compact.copy(
                    thumbnail = compact.thumbnail.copy(cornerPercent = next),
                )
            }
        }
    }

    fun setCompactThumbnailClickToggle(enabled: Boolean) {
        val state = compactState.value
        if (state.thumbnail.clickTogglesPlayPause == enabled) return
        commitCompact(StyleEditorCompactField.THUMBNAIL_CLICK_TOGGLES) { document ->
            document.withCompact { compact ->
                compact.copy(
                    thumbnail = compact.thumbnail.copy(clickTogglesPlayPause = enabled),
                )
            }
        }
    }

    fun setCompactThumbnailShowPause(show: Boolean) {
        val state = compactState.value
        if (state.thumbnail.showPauseButton == show) return
        commitCompact(StyleEditorCompactField.THUMBNAIL_PAUSE_BUTTON) { document ->
            document.withCompact { compact ->
                compact.copy(thumbnail = compact.thumbnail.copy(showPauseButton = show))
            }
        }
    }

    fun setCompactThumbnailRotation(rotation: ThumbnailRotation) {
        val state = compactState.value
        if (state.thumbnail.rotation == rotation) return
        commitCompact(StyleEditorCompactField.THUMBNAIL_ROTATION) { document ->
            document.withCompact { compact ->
                compact.copy(thumbnail = compact.thumbnail.copy(rotation = rotation))
            }
        }
    }

    fun setCompactButtonColorRole(role: StyleColorRole?) {
        if (compactPending.value != null) return
        val state = compactState.value
        val id = state.activeId ?: return
        if (role == StyleColorRole.CUSTOM) {
            val existing = state.buttonColor
            val existingHex = existing?.customHex
            if (existing != null && existing.role == StyleColorRole.CUSTOM &&
                existingHex != null && ColorSeed.parse(existingHex) != null
            ) {
                return
            }
            compactFailure.value = StyleEditorCompactFailure(
                StyleEditorCompactField.BUTTON_COLOR_ROLE,
                StyleEditorAppearanceFailureKind.REJECTED,
                id,
                "nowPlaying.compact.buttonColor.customHex: enter a #RRGGBB or #AARRGGBB colour for a custom colour",
            )
            return
        }
        val next = role?.let { StyleColorChoice(role = it) }
        if (state.buttonColor == next) return
        commitCompact(StyleEditorCompactField.BUTTON_COLOR_ROLE) { document ->
            document.withCompact { compact -> compact.copy(buttonColor = next) }
        }
    }

    fun setCompactButtonColorHex(text: String) {
        if (compactPending.value != null) return
        val state = compactState.value
        val id = state.activeId ?: return
        val trimmed = text.trim()
        if (ColorSeed.parse(trimmed) == null) {
            compactFailure.value = StyleEditorCompactFailure(
                StyleEditorCompactField.BUTTON_COLOR_HEX,
                StyleEditorAppearanceFailureKind.REJECTED,
                id,
                "nowPlaying.compact.buttonColor.customHex: expected a #RRGGBB or #AARRGGBB colour, got '$trimmed'",
            )
            return
        }
        val next = StyleColorChoice(role = StyleColorRole.CUSTOM, customHex = trimmed)
        if (state.buttonColor == next) return
        commitCompact(StyleEditorCompactField.BUTTON_COLOR_HEX) { document ->
            document.withCompact { compact -> compact.copy(buttonColor = next) }
        }
    }

    fun setCompactProgressColorRole(role: StyleColorRole?) {
        if (compactPending.value != null) return
        val state = compactState.value
        val id = state.activeId ?: return
        if (role == StyleColorRole.CUSTOM) {
            val existing = state.progressColor
            val existingHex = existing?.customHex
            if (existing != null && existing.role == StyleColorRole.CUSTOM &&
                existingHex != null && ColorSeed.parse(existingHex) != null
            ) {
                return
            }
            compactFailure.value = StyleEditorCompactFailure(
                StyleEditorCompactField.PROGRESS_COLOR_ROLE,
                StyleEditorAppearanceFailureKind.REJECTED,
                id,
                "nowPlaying.compact.progress.color.customHex: enter a #RRGGBB or #AARRGGBB colour for a custom colour",
            )
            return
        }
        val next = role?.let { StyleColorChoice(role = it) }
        if (state.progressColor == next) return
        commitCompact(StyleEditorCompactField.PROGRESS_COLOR_ROLE) { document ->
            document.withCompact { compact ->
                compact.copy(progress = compact.progress.copy(color = next))
            }
        }
    }

    fun setCompactProgressColorHex(text: String) {
        if (compactPending.value != null) return
        val state = compactState.value
        val id = state.activeId ?: return
        val trimmed = text.trim()
        if (ColorSeed.parse(trimmed) == null) {
            compactFailure.value = StyleEditorCompactFailure(
                StyleEditorCompactField.PROGRESS_COLOR_HEX,
                StyleEditorAppearanceFailureKind.REJECTED,
                id,
                "nowPlaying.compact.progress.color.customHex: expected a #RRGGBB or #AARRGGBB colour, got '$trimmed'",
            )
            return
        }
        val next = StyleColorChoice(role = StyleColorRole.CUSTOM, customHex = trimmed)
        if (state.progressColor == next) return
        commitCompact(StyleEditorCompactField.PROGRESS_COLOR_HEX) { document ->
            document.withCompact { compact ->
                compact.copy(progress = compact.progress.copy(color = next))
            }
        }
    }

    fun setCompactProgressInvert(invert: Boolean) {
        val state = compactState.value
        if (state.progressInvertColors == invert) return
        commitCompact(StyleEditorCompactField.PROGRESS_INVERT) { document ->
            document.withCompact { compact ->
                compact.copy(progress = compact.progress.copy(invertColors = invert))
            }
        }
    }

    fun stepCompactSeekBack(offset: Int) {
        if (offset == 0) return
        val current = compactState.value.seek.backSeconds
        val next = current + offset * COMPACT_SEEK_STEP_SECONDS
        if (next !in COMPACT_SEEK_RANGE || next == current) return
        commitCompact(StyleEditorCompactField.SEEK_BACK) { document ->
            document.withCompact { compact ->
                compact.copy(seek = compact.seek.copy(backSeconds = next))
            }
        }
    }

    fun stepCompactSeekForward(offset: Int) {
        if (offset == 0) return
        val current = compactState.value.seek.forwardSeconds
        val next = current + offset * COMPACT_SEEK_STEP_SECONDS
        if (next !in COMPACT_SEEK_RANGE || next == current) return
        commitCompact(StyleEditorCompactField.SEEK_FORWARD) { document ->
            document.withCompact { compact ->
                compact.copy(seek = compact.seek.copy(forwardSeconds = next))
            }
        }
    }

    fun resetCompactField(field: StyleEditorCompactField) {
        if (compactPending.value != null) return
        val state = compactState.value
        if (!state.canReset(field)) return
        val id = state.activeId ?: return
        val revision = state.revision
        if (revision == null) {
            compactFailure.value = StyleEditorCompactFailure(
                field,
                StyleEditorAppearanceFailureKind.FAILED,
                id,
                "the style could not be read",
            )
            return
        }
        compactPending.value = field
        compactFailure.value = null
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                commands.reset(StyleEditTarget(id, revision), StyleResetScope.Field(field.resetPath))
            }
            compactFailure.value = result.compactFailure(field, id)
            if (compactPending.value == field) compactPending.value = null
        }
    }

    private fun commitCompact(
        field: StyleEditorCompactField,
        transform: (StyleDocument) -> StyleDocument,
    ) {
        if (compactPending.value != null) return
        val state = compactState.value
        val id = state.activeId ?: return
        val revision = state.revision
        if (revision == null) {
            compactFailure.value = StyleEditorCompactFailure(
                field,
                StyleEditorAppearanceFailureKind.FAILED,
                id,
                "the style could not be read",
            )
            return
        }
        compactPending.value = field
        compactFailure.value = null
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                commands.commitEdit(StyleEditTarget(id, revision), transform)
            }
            compactFailure.value = result.compactFailure(field, id)
            if (compactPending.value == field) compactPending.value = null
        }
    }

    private fun StyleDocument.withCompact(
        transform: (StyleCompactPlayer) -> StyleCompactPlayer,
    ): StyleDocument = copy(nowPlaying = nowPlaying.copy(compact = transform(nowPlaying.compact)))

    private fun StyleInsets.marginFor(field: StyleEditorCompactField): Float = when (field) {
        StyleEditorCompactField.MARGIN_TOP -> top
        StyleEditorCompactField.MARGIN_START -> start
        StyleEditorCompactField.MARGIN_END -> end
        StyleEditorCompactField.MARGIN_BOTTOM -> bottom
        else -> error("not a margin field: $field")
    }

    private fun StyleInsets.withMargin(
        field: StyleEditorCompactField,
        value: Float,
    ): StyleInsets = when (field) {
        StyleEditorCompactField.MARGIN_TOP -> copy(top = value)
        StyleEditorCompactField.MARGIN_START -> copy(start = value)
        StyleEditorCompactField.MARGIN_END -> copy(end = value)
        StyleEditorCompactField.MARGIN_BOTTOM -> copy(bottom = value)
        else -> error("not a margin field: $field")
    }

    private fun StyleMutationResult.compactFailure(
        field: StyleEditorCompactField,
        id: String,
    ): StyleEditorCompactFailure? = when (this) {
        is StyleMutationResult.Saved,
        is StyleMutationResult.Deleted,
        is StyleMutationResult.Switched,
        -> null

        is StyleMutationResult.Rejected -> StyleEditorCompactFailure(
            field,
            StyleEditorAppearanceFailureKind.REJECTED,
            id,
            firstMessage,
        )

        is StyleMutationResult.StaleStyle -> StyleEditorCompactFailure(
            field,
            StyleEditorAppearanceFailureKind.STALE,
            id,
            "the style changed before the change was applied",
        )

        is StyleMutationResult.NotFound -> StyleEditorCompactFailure(
            field,
            StyleEditorAppearanceFailureKind.NOT_FOUND,
            id,
            "the style is no longer available",
        )

        is StyleMutationResult.Failed -> StyleEditorCompactFailure(
            field,
            StyleEditorAppearanceFailureKind.FAILED,
            id,
            detail,
        )

        is StyleMutationResult.Partial -> StyleEditorCompactFailure(
            field,
            StyleEditorAppearanceFailureKind.PARTIAL,
            id,
            detail,
        )
    }

    private fun commitNowPlaying(
        kind: StyleEditorCommandKind,
        command: suspend (StyleEditTarget, StyleEditorPlayerSurface) -> StyleMutationResult,
    ) {
        if (nowPlayingPending.value) return
        val state = nowPlayingState.value
        val target = state.editTarget()
        if (target == null) {
            nowPlayingFailure.value = StyleEditorCommandFailure(
                kind,
                state.activeId ?: "",
                "the style could not be read",
            )
            return
        }
        val surface = state.surface
        nowPlayingPending.value = true
        nowPlayingFailure.value = null
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { command(target, surface) }
            nowPlayingFailure.value = result.commandFailure(kind, target.id)
            nowPlayingPending.value = false
        }
    }

    /**
     * TODO 7c: moves one Home row one stored position through the committed-edit
     * seam — one write, one session Undo entry, the D-116 Q6 auto-copy for a
     * built-in, and the 7a `withSectionMoved` transform (`style-layout.md` §Home
     * composition). The screen offers the button only inside the stored range;
     * the command repeats the check before any write.
     */
    fun moveHomeSection(section: HomeSection, offset: Int) {
        commitHome(StyleEditorCommandKind.MOVE_SECTION) { target ->
            commands.moveHomeSection(target, section, offset)
        }
    }

    /**
     * TODO 7c: hides or shows one Home row. Hiding moves it to the Hidden rows
     * section and keeps its stored position, so showing it back restores the
     * order without a reset; re-selecting the stored visibility writes nothing.
     */
    fun setHomeSectionVisible(section: HomeSection, visible: Boolean) {
        val current = homeState.value.rows
            .plus(homeState.value.hiddenRows)
            .firstOrNull { it.section == section }
            ?: return
        if (current.visible == visible) return
        commitHome(StyleEditorCommandKind.SET_SECTION_VISIBLE) { target ->
            commands.setHomeSectionVisible(target, section, visible)
        }
    }

    /** TODO 7c: one column step for one Library list in one orientation. */
    fun stepLibraryColumns(
        list: LibraryList,
        orientation: StyleEditorLibraryOrientation,
        offset: Int,
    ) {
        val row = libraryState.value.rows.firstOrNull { it.list == list } ?: return
        if (!row.canStep(orientation, offset)) return
        commitLibrary(StyleEditorCommandKind.SET_LIBRARY_COLUMNS) { target ->
            commands.stepLibraryColumns(target, list, orientation, offset)
        }
    }

    /** One spacing-dp step for one Library surface in one orientation. */
    fun stepLibrarySpacing(
        list: LibraryList,
        orientation: StyleEditorLibraryOrientation,
        offset: Int,
    ) {
        val row = libraryState.value.spacingRows.firstOrNull { it.list == list } ?: return
        if (!row.canStep(orientation, offset)) return
        commitLibrary(StyleEditorCommandKind.SET_LIBRARY_SPACING) { target ->
            commands.stepLibrarySpacing(target, list, orientation, offset)
        }
    }

    /** Selects one detail header's thumbnail style. */
    fun setHeaderThumbnail(header: StyleEditorLibraryHeader, style: HeaderThumbnailStyle) {
        val state = libraryState.value
        if (state.headerThumbnails.styleFor(header) == style) return
        commitLibrary(StyleEditorCommandKind.SET_LIBRARY_HEADER_THUMBNAIL) { target ->
            commands.setHeaderThumbnail(target, header, style)
        }
    }

    /** Sets one artist-page section's collapsed default. */
    fun setLibraryCollapsed(section: StyleEditorLibraryCollapsedSection, collapsed: Boolean) {
        val state = libraryState.value
        if (state.collapsed.isCollapsed(section) == collapsed) return
        commitLibrary(StyleEditorCommandKind.SET_LIBRARY_COLLAPSED) { target ->
            commands.setLibraryCollapsed(target, section, collapsed)
        }
    }

    /** Shows or hides the Library section item count. */
    fun setLibraryShowItemCount(visible: Boolean) {
        if (libraryState.value.showItemCount == visible) return
        commitLibrary(StyleEditorCommandKind.SET_LIBRARY_ITEM_COUNT) { target ->
            commands.setLibraryShowItemCount(target, visible)
        }
    }

    /** Sets the ordered row-info song fields (at most two, unique). */
    fun setLibrarySongInfo(fields: List<RowInfoField>) {
        if (libraryState.value.songInfo == fields) return
        commitLibrary(StyleEditorCommandKind.SET_LIBRARY_SONG_INFO) { target ->
            commands.setLibrarySongInfo(target, fields)
        }
    }

    /** Restores one Library control from the derivation base. */
    fun resetLibraryField(field: StyleEditorLibraryResetField) {
        if (libraryPending.value) return
        val state = libraryState.value
        if (!state.canReset(field)) return
        val target = styleTarget(
            state.activeId,
            state.revision,
            StyleEditorCommandKind.RESET_LIBRARY_FIELD,
            libraryFailure,
        ) ?: return
        libraryPending.value = true
        libraryFailure.value = null
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                commands.reset(target, StyleResetScope.Field(field.path))
            }
            libraryFailure.value = result.commandFailure(
                StyleEditorCommandKind.RESET_LIBRARY_FIELD,
                target.id,
            )
            libraryPending.value = false
        }
    }

    /** Restores the whole `pages` section from the derivation base. */
    fun resetLibraryScreen() {
        if (libraryPending.value) return
        val state = libraryState.value
        if (!state.canResetLibrary) return
        val target = styleTarget(
            state.activeId,
            state.revision,
            StyleEditorCommandKind.RESET_LIBRARY,
            libraryFailure,
        ) ?: return
        libraryPending.value = true
        libraryFailure.value = null
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                commands.reset(target, StyleResetScope.Section(StyleSection.PAGES))
            }
            libraryFailure.value = result.commandFailure(StyleEditorCommandKind.RESET_LIBRARY, target.id)
            libraryPending.value = false
        }
    }

    private fun commitHome(
        kind: StyleEditorCommandKind,
        command: suspend (StyleEditTarget) -> StyleMutationResult,
    ) {
        if (homePending.value) return
        val state = homeState.value
        val target = styleTarget(state.activeId, state.revision, kind, homeFailure) ?: return
        homePending.value = true
        homeFailure.value = null
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { command(target) }
            homeFailure.value = result.commandFailure(kind, target.id)
            homePending.value = false
        }
    }

    private fun commitLibrary(
        kind: StyleEditorCommandKind,
        command: suspend (StyleEditTarget) -> StyleMutationResult,
    ) {
        if (libraryPending.value) return
        val state = libraryState.value
        val target = styleTarget(state.activeId, state.revision, kind, libraryFailure) ?: return
        libraryPending.value = true
        libraryFailure.value = null
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { command(target) }
            libraryFailure.value = result.commandFailure(kind, target.id)
            libraryPending.value = false
        }
    }

    /** Hides or shows one tab in place; hiding Settings is blocked when unreachable. */
    fun setNavigationTabVisible(tab: NavTab, visible: Boolean) {
        val state = navigationState.value
        if (navigationPending.value) return
        val entry = state.navigation.tabs.firstOrNull { it.tab == tab } ?: return
        if (entry.visible == visible) return
        val next = state.navigation.withTabVisible(tab, visible) ?: return
        if (!visible && tab == NavTab.SETTINGS && !settingsReachable(next)) {
            navigationFailure.value = null
            if (state.hideSettingsWarningSuppressed) {
                hideSettingsWarningDialog.value = false
                hideSettingsInlineWarning.value = true
            } else {
                hideSettingsInlineWarning.value = false
                hideSettingsWarningDialog.value = true
            }
            return
        }
        hideSettingsWarningDialog.value = false
        hideSettingsInlineWarning.value = false
        commitNavigation { current -> current.withTabVisible(tab, visible) }
    }

    /** Moves one tab one stored position; hidden neighbours cannot be crossed. */
    fun moveNavigationTab(tab: NavTab, offset: Int) {
        commitNavigation { current -> current.withTabMoved(tab, offset) }
    }

    fun setNavigationType(orientation: StyleEditorNavigationOrientation, type: NavigationType) {
        commitNavigation { current -> current.withType(orientation, type) }
    }

    fun setNavigationInverted(inverted: Boolean) {
        commitNavigation { current -> current.copy(inverted = inverted) }
    }

    fun setNavigationTransparency(transparency: Float) {
        val value = transparency.coerceIn(0f, 1f)
        commitNavigation { current -> current.copy(transparency = value) }
    }

    fun setFloatingBarEnabled(enabled: Boolean) {
        commitNavigation { current ->
            current.withFloatingBar(current.floatingBar.copy(enabled = enabled))
        }
    }

    fun setFloatingBarFullWidth(fullWidth: Boolean) {
        commitNavigation { current ->
            current.withFloatingBar(current.floatingBar.copy(fullWidth = fullWidth))
        }
    }

    fun setFloatingBarHorizontalPadding(paddingDp: Float) {
        val value = paddingDp.coerceIn(0f, 32f)
        commitNavigation { current ->
            current.withFloatingBar(current.floatingBar.copy(horizontalPaddingDp = value))
        }
    }

    fun setStatusBarProtectionEnabled(enabled: Boolean) {
        commitNavigation { current ->
            current.withStatusBar(current.statusBar.copy(enabled = enabled))
        }
    }

    fun setStatusBarTransparency(transparency: Float) {
        val value = transparency.coerceIn(0f, 1f)
        commitNavigation { current ->
            current.withStatusBar(current.statusBar.copy(transparency = value))
        }
    }

    fun setNavigationBarProtectionEnabled(enabled: Boolean) {
        commitNavigation { current ->
            current.withNavigationBar(current.navigationBar.copy(enabled = enabled))
        }
    }

    fun setNavigationBarTransparency(transparency: Float) {
        val value = transparency.coerceIn(0f, 1f)
        commitNavigation { current ->
            current.withNavigationBar(current.navigationBar.copy(transparency = value))
        }
    }

    fun setHomeSettingsShortcut(enabled: Boolean) {
        hideSettingsInlineWarning.value = false
        commitNavigation { current ->
            current.withSettingsShortcut(current.settingsShortcut.copy(home = enabled))
        }
    }

    fun setLibrarySettingsShortcut(enabled: Boolean) {
        hideSettingsInlineWarning.value = false
        commitNavigation { current ->
            current.withSettingsShortcut(current.settingsShortcut.copy(library = enabled))
        }
    }

    fun resetNavigationField(field: StyleEditorNavigationField) {
        if (!navigationState.value.canReset(field)) return
        resetNavigation(StyleResetScope.Field(field.path))
    }

    fun resetNavigationTabs() {
        if (!navigationState.value.canResetTabs) return
        resetNavigation(StyleResetScope.Field(StyleEditorNavigationField.TABS.path))
    }

    fun resetNavigationScreen() {
        if (!navigationState.value.canResetNavigation) return
        resetNavigation(StyleResetScope.Section(StyleSection.NAVIGATION))
    }

    fun dismissHideSettingsWarning(doNotShowAgain: Boolean = false) {
        hideSettingsWarningDialog.value = false
        if (doNotShowAgain && !navigationState.value.hideSettingsWarningSuppressed) {
            viewModelScope.launch {
                navigationWarningPreferences.setHideSettingsWarningSuppressed(true)
            }
        }
    }

    private fun commitNavigation(transform: (StyleNavigation) -> StyleNavigation?) {
        if (navigationPending.value) return
        val state = navigationState.value
        val id = state.activeId
        val revision = state.revision
        if (id == null || revision == null) {
            navigationFailure.value = StyleEditorCommandFailure(
                StyleEditorCommandKind.EDIT_NAVIGATION,
                id ?: "",
                "the style could not be read",
            )
            return
        }
        val next = transform(state.navigation)
        if (next == null || next == state.navigation) return
        val currentDocument = activeStyleProjection.value.document
        if (currentDocument != null) {
            val issues = currentDocument.copy(navigation = next).navigationSemanticIssues()
            if (issues.isNotEmpty()) {
                navigationFailure.value = StyleEditorCommandFailure(
                    StyleEditorCommandKind.EDIT_NAVIGATION,
                    id,
                    issues.first().message,
                )
                return
            }
        }
        navigationPending.value = true
        navigationFailure.value = null
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                commands.commitEdit(StyleEditTarget(id, revision)) { document ->
                    val transformed = transform(document.navigation) ?: document.navigation
                    val candidate = document.copy(navigation = transformed)
                    if (candidate.navigationSemanticIssues().isEmpty()) candidate else document
                }
            }
            navigationFailure.value = result.commandFailure(
                StyleEditorCommandKind.EDIT_NAVIGATION,
                id,
            )
            if (result is StyleMutationResult.Saved) {
                hideSettingsWarningDialog.value = false
                hideSettingsInlineWarning.value = false
            }
            navigationPending.value = false
        }
    }

    private fun resetNavigation(scope: StyleResetScope) {
        if (navigationPending.value) return
        val state = navigationState.value
        val id = state.activeId
        val revision = state.revision
        if (id == null || revision == null) {
            navigationFailure.value = StyleEditorCommandFailure(
                StyleEditorCommandKind.RESET_NAVIGATION,
                id ?: "",
                "the style could not be read",
            )
            return
        }
        navigationPending.value = true
        navigationFailure.value = null
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                commands.reset(StyleEditTarget(id, revision), scope)
            }
            navigationFailure.value = result.commandFailure(
                StyleEditorCommandKind.RESET_NAVIGATION,
                id,
            )
            if (result is StyleMutationResult.Saved) {
                hideSettingsWarningDialog.value = false
                hideSettingsInlineWarning.value = false
            }
            navigationPending.value = false
        }
    }

    private fun styleTarget(
        id: String?,
        revision: StyleRevision?,
        kind: StyleEditorCommandKind,
        failure: MutableStateFlow<StyleEditorCommandFailure?>,
    ): StyleEditTarget? {
        if (id != null && revision != null) return StyleEditTarget(id, revision)
        failure.value = StyleEditorCommandFailure(kind, id ?: "", "the style could not be read")
        return null
    }

    /**
     * TODO 8b: inserts one template placeholder at the caret of one now-playing
     * text slot through the committed-edit seam — exactly one `commitEdit`
     * carrying the revision the screen last observed (the active style's stored
     * document), so the 5d session Undo rules apply unchanged. No new UI lives
     * here; the 8f2 editor screen calls this with its caret position.
     */
    fun insertTemplatePlaceholder(
        surface: StyleEditorPlayerSurface,
        slot: StyleEditorTextSlot,
        caret: Int,
        placeholder: StyleTemplatePlaceholder,
    ) {
        if (nowPlayingPending.value) return
        val state = nowPlayingState.value
        val target = state.editTarget()
        if (target == null) {
            templateInsertFailure.value = StyleEditorCommandFailure(
                StyleEditorCommandKind.INSERT_TEMPLATE,
                state.activeId ?: "",
                "the style could not be read",
            )
            return
        }
        nowPlayingPending.value = true
        templateInsertFailure.value = null
        viewModelScope.launch {
            val result = withContext(ioDispatcher) {
                commands.insertTemplatePlaceholderAtCaret(
                    target,
                    surface,
                    slot,
                    caret,
                    placeholder,
                )
            }
            templateInsertFailure.value =
                result.commandFailure(StyleEditorCommandKind.INSERT_TEMPLATE, target.id)
            nowPlayingPending.value = false
        }
    }

    /**
     * The id and revision the editor last projected. A command never re-reads
     * them at click time (T8R-F2): an external write between observation and
     * click must surface as `StaleStyle`, never be transformed silently.
     */
    private fun StyleEditorNowPlayingState.editTarget(): StyleEditTarget? {
        val id = activeId ?: return null
        val revision = revision ?: return null
        return StyleEditTarget(id, revision)
    }

    private fun StyleMutationResult.commandFailure(
        kind: StyleEditorCommandKind,
        id: String,
    ): StyleEditorCommandFailure? = when (this) {
        is StyleMutationResult.Saved,
        is StyleMutationResult.Deleted,
        is StyleMutationResult.Switched,
        -> null

        is StyleMutationResult.Rejected ->
            StyleEditorCommandFailure(kind, id, firstMessage)

        is StyleMutationResult.Failed ->
            StyleEditorCommandFailure(kind, id, detail)

        is StyleMutationResult.Partial ->
            StyleEditorCommandFailure(kind, id, detail, partial = true)

        is StyleMutationResult.NotFound ->
            StyleEditorCommandFailure(kind, id, "the style is no longer available")

        is StyleMutationResult.StaleStyle ->
            StyleEditorCommandFailure(kind, id, "the style changed before the command was applied")
    }

    private fun switchFailure(
        id: String,
        result: StyleMutationResult,
    ): StyleEditorSwitchFailure? = when (result) {
        is StyleMutationResult.Switched -> null
        is StyleMutationResult.Rejected -> StyleEditorSwitchFailure.Rejected(id, result.firstMessage)
        is StyleMutationResult.Failed -> StyleEditorSwitchFailure.Failed(id, result.detail)
        is StyleMutationResult.Partial -> StyleEditorSwitchFailure.Failed(id, result.detail)
        is StyleMutationResult.NotFound ->
            StyleEditorSwitchFailure.Failed(id, "the style is no longer available")
        is StyleMutationResult.StaleStyle ->
            StyleEditorSwitchFailure.Failed(id, "the style changed while it was being applied")
        is StyleMutationResult.Saved,
        is StyleMutationResult.Deleted,
        -> StyleEditorSwitchFailure.Failed(id, "the switch ended without applying the style")
    }
}
