package app.omnisonic.core.data.db

/**
 * One Home row over the local catalog (D-99/D-111). [songRowId] is null when
 * the event or flag outlives a pruned song row; the identity below is the
 * stable key either way. [playedAtMs] is set for Recently played, [favoriteAt]
 * for Favorites, and null in the other section's query.
 */
data class HomeSongRow(
    val providerId: Long,
    val externalId: String,
    val songRowId: Long?,
    val title: String,
    val displayArtist: String?,
    val albumTitle: String?,
    val imagePath: String?,
    val eventId: Long?,
    val playedAtMs: Long?,
    val favoriteAt: Long?,
)

/**
 * One Home album row. [albumId] is the local insert identity (D-111's
 * "added to Omnisonic"), never the server `updatedAt`.
 */
data class HomeAlbumRow(
    val albumId: Long,
    val providerId: Long,
    val externalId: String?,
    val title: String,
    val displayArtist: String?,
    val imagePath: String?,
    val playCount: Int,
    val lastPlayed: Long?,
)
