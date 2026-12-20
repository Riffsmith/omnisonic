package app.omnisonic.core.data.backup

import app.omnisonic.core.data.style.StyleListEntry
import app.omnisonic.core.data.style.StyleMutationCoordinator
import app.omnisonic.core.data.style.StyleMutationResult
import app.omnisonic.core.data.style.StyleOrigin
import app.omnisonic.core.data.style.StyleReadResult
import app.omnisonic.core.data.style.StyleRepository
import app.omnisonic.core.model.style.StyleDocument
import app.omnisonic.core.model.style.StyleIssue

/** One shipped built-in a restore can use as the restored style's D-82 base. */
data class BackupStyleBaseOption(
    val id: String,
    val name: String,
)

/**
 * The style half of a restore preflight (D-85/D-86). It is produced from a
 * [ParsedBackup] — whose style entry was already migrated, decoded and
 * normalized before any Room or settings write — and describes what a restore
 * must decide before the style is written:
 *
 * - [Absent]: the backup carries no style entry.
 * - [Ready]: a recorded derivation base that is a shipped built-in; restore it as
 *   one `restoreWrite` with that base.
 * - [BaseChoiceRequired]: the backup was written before `styleBaseId` existed.
 *   The user must name a base — the application default listed first — instead
 *   of the restore silently assigning one.
 * - [Rejected]: the style or its recorded base does not validate; nothing may be
 *   restored from this backup.
 */
sealed interface BackupStylePlan {

    data object Absent : BackupStylePlan

    data class Ready(
        val document: StyleDocument,
        val baseId: String,
    ) : BackupStylePlan

    data class BaseChoiceRequired(
        val document: StyleDocument,
        val options: List<BackupStyleBaseOption>,
    ) : BackupStylePlan

    data class Rejected(
        val summary: String,
        val issues: List<StyleIssue> = emptyList(),
    ) : BackupStylePlan
}

/**
 * The truthful result of the style restore step (D-86). [RestoredActive] means
 * the style committed and the active pointer switched; [SavedInactive] means the
 * style committed but the app is not painting it — either activation was not
 * requested or the pointer write failed — with the coordinator's own reason.
 */
sealed interface BackupStyleRestoreOutcome {

    data object Absent : BackupStyleRestoreOutcome

    data class RestoredActive(
        val styleId: String,
        val styleName: String,
    ) : BackupStyleRestoreOutcome

    data class SavedInactive(
        val styleId: String,
        val styleName: String,
        val reason: String,
    ) : BackupStyleRestoreOutcome

    data class Rejected(val summary: String) : BackupStyleRestoreOutcome
}

/**
 * The style step of backup restore (TODO 5e): one preflight and one write.
 *
 * [plan] only reads: it never writes Room, settings, the style file or the
 * active pointer, so an invalid style or base is discovered before anything is
 * applied (D-85). [apply] is called by the backup screen **after**
 * `BackupRestorer.restore` has succeeded — D-86 activates only after the data
 * restore — through the 5a0 coordinator's `restoreWrite`, so the D-83 collision
 * policy, the derivation entry and the one mutation lock are reused unchanged.
 * A pointer failure returns a `Partial` from the coordinator and is reported as
 * [BackupStyleRestoreOutcome.SavedInactive], never as success.
 */
class StyleBackupRestore(
    private val repository: StyleRepository,
    private val coordinator: StyleMutationCoordinator,
    private val defaultStyleId: String,
) {

    fun plan(parsed: ParsedBackup): BackupStylePlan {
        val document = parsed.styleDocument
            ?: return if (parsed.styleProfileJson == null) {
                BackupStylePlan.Absent
            } else {
                BackupStylePlan.Rejected("the backup's style entry could not be read")
            }
        val baseId = parsed.styleBaseId
        if (baseId != null) {
            if (repository.readBuiltIn(baseId) !is StyleReadResult.Loaded) {
                return BackupStylePlan.Rejected(
                    "the backup names the style base '$baseId', which this build does not ship",
                    listOf(StyleIssue("styleBaseId", "not a shipped built-in")),
                )
            }
            return BackupStylePlan.Ready(document, baseId)
        }
        val options = baseOptions()
        if (options.isEmpty()) {
            return BackupStylePlan.Rejected(
                "no built-in style is available to use as this style's base",
            )
        }
        // D-86/Q16: an older backup has no recorded base, so the user must
        // choose one. The application default is listed first and is never
        // assigned silently.
        return BackupStylePlan.BaseChoiceRequired(document, options)
    }

    /** Restores a style whose base the backup recorded. */
    suspend fun apply(
        plan: BackupStylePlan.Ready,
        activate: Boolean = true,
    ): BackupStyleRestoreOutcome = write(plan.document, plan.baseId, activate)

    /** Restores an older backup's style against the base the user chose. */
    suspend fun apply(
        plan: BackupStylePlan.BaseChoiceRequired,
        chosenBaseId: String,
        activate: Boolean = true,
    ): BackupStyleRestoreOutcome {
        if (repository.readBuiltIn(chosenBaseId) !is StyleReadResult.Loaded) {
            return BackupStyleRestoreOutcome.Rejected(
                "the chosen base '$chosenBaseId' is not a shipped built-in; nothing was restored",
            )
        }
        return write(plan.document, chosenBaseId, activate)
    }

    private suspend fun write(
        document: StyleDocument,
        baseId: String,
        activate: Boolean,
    ): BackupStyleRestoreOutcome =
        when (val result = coordinator.restoreWrite(document, baseId, activate)) {
            is StyleMutationResult.Saved -> when {
                result.activated -> BackupStyleRestoreOutcome.RestoredActive(
                    result.id,
                    result.document.name,
                )

                activate -> BackupStyleRestoreOutcome.SavedInactive(
                    result.id,
                    result.document.name,
                    "the style was saved but the active style did not change",
                )

                else -> BackupStyleRestoreOutcome.SavedInactive(
                    result.id,
                    result.document.name,
                    "the style was saved and is not active",
                )
            }

            is StyleMutationResult.Partial -> {
                val committed = result.committed
                if (committed == null) {
                    BackupStyleRestoreOutcome.Rejected(result.detail)
                } else {
                    BackupStyleRestoreOutcome.SavedInactive(
                        committed.id,
                        committed.name,
                        "the style was saved but the active style did not change: ${result.detail}",
                    )
                }
            }

            is StyleMutationResult.Rejected -> BackupStyleRestoreOutcome.Rejected(
                result.errors.first().message,
            )

            is StyleMutationResult.Failed -> BackupStyleRestoreOutcome.Rejected(result.detail)

            is StyleMutationResult.NotFound,
            is StyleMutationResult.StaleStyle,
            is StyleMutationResult.Deleted,
            is StyleMutationResult.Switched,
            -> BackupStyleRestoreOutcome.Rejected("the style was not restored")
        }

    private fun baseOptions(): List<BackupStyleBaseOption> =
        repository.listing()
            .mapNotNull { entry ->
                if (entry is StyleListEntry.Valid && entry.origin == StyleOrigin.BUILT_IN) {
                    BackupStyleBaseOption(entry.id, entry.name)
                } else {
                    null
                }
            }
            .sortedWith(
                compareBy<BackupStyleBaseOption> { it.id != defaultStyleId }.thenBy { it.name },
            )
}
