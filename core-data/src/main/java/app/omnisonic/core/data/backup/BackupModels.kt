package app.omnisonic.core.data.backup

import app.omnisonic.core.data.history.HistoryPreferencesStore
import app.omnisonic.core.model.style.StyleDocument
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class BackupManifest(
    /** Required on decode: a manifest without a version is rejected as malformed. */
    val formatVersion: Int,
    val appVersion: String,
    val createdAtMs: Long,
    val providers: List<ProviderBackupSection> = emptyList(),
    val settingsEntry: String = BackupFormat.SETTINGS_ENTRY,
    val styleEntry: String? = null,
    /**
     * The built-in the backed-up style derives from (D-82 metadata carried into
     * the container, D-85). Absent on backups written before TODO 5e and on
     * backups that carry no style; restore then requires an explicit base
     * choice instead of silently assigning the application default. It is
     * validated as a shipped built-in before any read is accepted.
     */
    val styleBaseId: String? = null,
)

@JsonClass(generateAdapter = true)
data class ProviderBackupSection(
    val providerId: Long,
    val name: String,
    val userDataEntry: String,
    val eventsEntry: String,
    val songCount: Int,
    val eventCount: Int,
)

/** Locally-owned song state; identity is [externalId], or [filePath] for local files. */
@JsonClass(generateAdapter = true)
data class SongUserData(
    val externalId: String?,
    val filePath: String?,
    val playCount: Int,
    val lastPlayed: Long?,
    val skipped: Boolean,
    val lastSkipped: Long?,
    val userRating: Int?,
    val isFavorite: Boolean,
    val favoriteAt: Long?,
    val resumeMs: Long?,
    val resumeUpdatedAt: Long?,
)

/** One `play_events` row without its local row id; restore keys on (`externalId`, `playedAtMs`). */
@JsonClass(generateAdapter = true)
data class PlayEventRecord(
    val externalId: String,
    val playedAtMs: Long,
    val dayStartMs: Long,
    val played: Boolean,
    val skipped: Boolean,
    val durationMs: Long,
)

@JsonClass(generateAdapter = true)
data class BackupSettingsSnapshot(
    val albumCountRule: String,
    val includeSupportingArtists: Boolean,
    val pausedProviderIds: List<Long>,
    val playThresholdPercent: Int = HistoryPreferencesStore.DEFAULT_PLAY_THRESHOLD_PERCENT,
    val resumeMinPositionMs: Long = HistoryPreferencesStore.DEFAULT_RESUME_MIN_POSITION_MS,
)

/**
 * The style a backup should carry (D-85): the typed active document plus the
 * D-82 derivation base. The writer normalizes the document through
 * `StyleWriter` — never arbitrary text — and validates [baseId] as a shipped
 * built-in before the container is opened, so a backup can never carry a
 * document this build cannot read back or a base it does not ship.
 */
data class BackupStylePayload(
    val document: StyleDocument,
    val baseId: String? = null,
)

data class BackupEntry(
    val name: String,
    val json: String,
)

data class BackupSnapshot(
    val manifest: BackupManifest,
    val entries: List<BackupEntry>,
)
