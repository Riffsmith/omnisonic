package app.omnisonic.core.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import app.omnisonic.core.data.db.HomeAlbumRow
import app.omnisonic.core.data.db.ProfileScope
import app.omnisonic.core.data.db.entity.AlbumEntity

@Dao
interface AlbumDao {

    @Upsert
    suspend fun upsertRow(album: AlbumEntity): Long

    @Transaction
    suspend fun upsert(album: AlbumEntity): Long {
        val existingId = album.id.takeIf { it != 0L }
            ?: album.externalId?.let { selectIdByProviderAndExternal(album.providerId, it) }
        return if (existingId == null) {
            upsertRow(album)
        } else {
            upsertRow(album.copy(id = existingId))
            existingId
        }
    }

    @Upsert
    suspend fun upsertRows(albums: List<AlbumEntity>)

    @Transaction
    suspend fun upsertAll(albums: List<AlbumEntity>) {
        albums.forEach { upsert(it) }
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOrIgnore(album: AlbumEntity): Long

    @Query("SELECT id FROM albums WHERE providerId = :providerId AND externalId = :externalId")
    suspend fun selectIdByProviderAndExternal(providerId: Long, externalId: String): Long?

    /** Server-owned columns only; locally-owned editorial and playback state is untouched. */
    @Query(
        """
        UPDATE albums SET
            title = :title,
            latinTitle = :latinTitle,
            sortTitle = :sortTitle,
            displayArtist = :displayArtist,
            year = :year,
            imagePath = :imagePath,
            durationMs = :durationMs,
            songCount = :songCount,
            genresJson = :genresJson,
            lastSeenSyncId = :lastSeenSyncId,
            updatedAt = :updatedAt
        WHERE providerId = :providerId AND externalId = :externalId
        """,
    )
    suspend fun updateServerFields(
        providerId: Long,
        externalId: String,
        title: String,
        latinTitle: String?,
        sortTitle: String?,
        displayArtist: String?,
        year: Int?,
        imagePath: String?,
        durationMs: Long?,
        songCount: Int,
        genresJson: String?,
        lastSeenSyncId: Long,
        updatedAt: Long,
    )

    @Transaction
    suspend fun upsertServerFields(album: AlbumEntity, lastSeenSyncId: Long): Long {
        insertOrIgnore(album.copy(lastSeenSyncId = lastSeenSyncId))
        updateServerFields(
            providerId = album.providerId,
            externalId = album.externalId ?: return 0,
            title = album.title,
            latinTitle = album.latinTitle,
            sortTitle = album.sortTitle,
            displayArtist = album.displayArtist,
            year = album.year,
            imagePath = album.imagePath,
            durationMs = album.durationMs,
            songCount = album.songCount,
            genresJson = album.genresJson,
            lastSeenSyncId = lastSeenSyncId,
            updatedAt = album.updatedAt,
        )
        return selectIdByProviderAndExternal(album.providerId, album.externalId) ?: 0
    }

    @Query("SELECT * FROM albums ORDER BY id")
    suspend fun selectAll(): List<AlbumEntity>

    /**
     * Alphabetical browse page (ProfileScope convention: `*Raw` query plus a
     * scope-taking wrapper — `ProfileScopeQueryTest`).
     */
    @Query(
        """
        SELECT * FROM albums
        WHERE instr(',' || :excludedProviderIdsCsv || ',', ',' || providerId || ',') = 0
            AND (
                NOT EXISTS (
                    SELECT 1 FROM songs
                    WHERE songs.albumId = albums.id AND songs.missingOnServer = 1
                )
                OR EXISTS (
                    SELECT 1 FROM songs
                    WHERE songs.albumId = albums.id AND songs.missingOnServer = 0
                )
            )
        ORDER BY COALESCE(sortTitle, title) COLLATE NOCASE, title COLLATE NOCASE, id
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun browseAlbumsRaw(excludedProviderIdsCsv: String, limit: Int, offset: Int): List<AlbumEntity>

    suspend fun browseAlbums(scope: ProfileScope, limit: Int, offset: Int): List<AlbumEntity> =
        browseAlbumsRaw(scope.excludedProviderIds.joinToString(","), limit, offset)

    @Query(
        """
        SELECT COUNT(*) FROM albums
        WHERE instr(',' || :excludedProviderIdsCsv || ',', ',' || providerId || ',') = 0
            AND (
                NOT EXISTS (
                    SELECT 1 FROM songs
                    WHERE songs.albumId = albums.id AND songs.missingOnServer = 1
                )
                OR EXISTS (
                    SELECT 1 FROM songs
                    WHERE songs.albumId = albums.id AND songs.missingOnServer = 0
                )
            )
        """,
    )
    suspend fun countAlbumsRaw(excludedProviderIdsCsv: String): Int

    suspend fun countAlbums(scope: ProfileScope): Int =
        countAlbumsRaw(scope.excludedProviderIds.joinToString(","))

    @Query("SELECT * FROM albums WHERE providerId = :providerId ORDER BY id")
    suspend fun selectByProvider(providerId: Long): List<AlbumEntity>

    @Query("SELECT * FROM albums WHERE id = :id")
    suspend fun selectById(id: Long): AlbumEntity?

    /**
     * Artist detail page (ProfileScope convention): albums linked through
     * `album_artists`, alphabetical. DISTINCT collapses multi-role credits
     * into one row.
     */
    @Query(
        """
        SELECT DISTINCT albums.* FROM albums
        JOIN album_artists ON album_artists.albumId = albums.id AND album_artists.artistId = :artistId
        WHERE instr(',' || :excludedProviderIdsCsv || ',', ',' || albums.providerId || ',') = 0
            AND (
                NOT EXISTS (
                    SELECT 1 FROM songs
                    WHERE songs.albumId = albums.id AND songs.missingOnServer = 1
                )
                OR EXISTS (
                    SELECT 1 FROM songs
                    WHERE songs.albumId = albums.id AND songs.missingOnServer = 0
                )
            )
        ORDER BY COALESCE(albums.sortTitle, albums.title) COLLATE NOCASE, albums.title COLLATE NOCASE, albums.id
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun artistAlbumsRaw(artistId: Long, excludedProviderIdsCsv: String, limit: Int, offset: Int): List<AlbumEntity>

    suspend fun artistAlbums(scope: ProfileScope, artistId: Long, limit: Int, offset: Int): List<AlbumEntity> =
        artistAlbumsRaw(artistId, scope.excludedProviderIds.joinToString(","), limit, offset)

    @Query("SELECT * FROM albums WHERE providerId = :providerId AND externalId = :externalId")
    suspend fun selectByProviderAndExternal(providerId: Long, externalId: String): AlbumEntity?

    @Query(
        """
        SELECT * FROM albums
        WHERE providerId = :providerId
        ORDER BY playCount DESC, lastPlayed DESC
        LIMIT :limit
        """,
    )
    suspend fun selectMostPlayed(providerId: Long, limit: Int): List<AlbumEntity>

    /**
     * Home Recently added (D-111): albums by local row id descending, i.e. the
     * order Omnisonic first inserted them. `updatedAt` is a server metadata
     * stamp and is deliberately absent from both the ordering and the
     * projection, so a sync can never relabel an old album as newly added.
     */
    @Query(
        """
        SELECT id AS albumId, providerId AS providerId, externalId AS externalId,
            title AS title, displayArtist AS displayArtist, imagePath AS imagePath,
            playCount AS playCount, lastPlayed AS lastPlayed
        FROM albums
        WHERE instr(',' || :excludedProviderIdsCsv || ',', ',' || providerId || ',') = 0
        ORDER BY id DESC
        LIMIT :limit
        """,
    )
    suspend fun homeRecentlyAddedAlbumsRaw(excludedProviderIdsCsv: String, limit: Int): List<HomeAlbumRow>

    suspend fun homeRecentlyAddedAlbums(scope: ProfileScope, limit: Int): List<HomeAlbumRow> =
        homeRecentlyAddedAlbumsRaw(scope.excludedProviderIds.joinToString(","), limit)

    /**
     * Home Most played (D-111): `playCount`, `lastPlayed`, then id descending.
     * Albums with no local play are not "most played" rows, so the count has
     * to be positive; an empty history is therefore a truthful empty section
     * rather than the whole library in arbitrary order.
     */
    @Query(
        """
        SELECT id AS albumId, providerId AS providerId, externalId AS externalId,
            title AS title, displayArtist AS displayArtist, imagePath AS imagePath,
            playCount AS playCount, lastPlayed AS lastPlayed
        FROM albums
        WHERE instr(',' || :excludedProviderIdsCsv || ',', ',' || providerId || ',') = 0
            AND playCount > 0
        ORDER BY playCount DESC, (lastPlayed IS NULL) ASC, lastPlayed DESC, id DESC
        LIMIT :limit
        """,
    )
    suspend fun homeMostPlayedAlbumsRaw(excludedProviderIdsCsv: String, limit: Int): List<HomeAlbumRow>

    suspend fun homeMostPlayedAlbums(scope: ProfileScope, limit: Int): List<HomeAlbumRow> =
        homeMostPlayedAlbumsRaw(scope.excludedProviderIds.joinToString(","), limit)

    @Query("SELECT MAX(lastSeenSyncId) FROM albums WHERE providerId = :providerId")
    suspend fun selectMaxLastSeenSyncId(providerId: Long): Long?

    /**
     * Albums of this provider that were not stamped by the current sync run
     * and have no remaining songs. Rows without any stamp are unseen too: the
     * caller (SubsonicLibrarySyncer.prune) may only reach pruning after the
     * FIX-02 safety guards confirmed the walk was complete.
     */
    @Query(
        """
        SELECT id FROM albums
        WHERE providerId = :providerId
            AND externalId IS NOT NULL
            AND (lastSeenSyncId IS NULL OR lastSeenSyncId != :runId)
            AND id NOT IN (
                SELECT DISTINCT albumId FROM songs
                WHERE providerId = :providerId AND albumId IS NOT NULL
            )
        """,
    )
    suspend fun selectUnseenWithoutSongsIds(providerId: Long, runId: Long): List<Long>

    @Query("DELETE FROM albums WHERE id IN (:ids)")
    suspend fun deleteByIdsChunk(ids: List<Long>)

    @Transaction
    suspend fun deleteByIds(ids: List<Long>) {
        ids.forEachSqlChunk { deleteByIdsChunk(it) }
    }

    @Query("DELETE FROM albums WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM albums")
    suspend fun deleteAll()
}
