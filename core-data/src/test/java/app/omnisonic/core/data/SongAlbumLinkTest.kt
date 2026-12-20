package app.omnisonic.core.data

import app.omnisonic.core.data.db.OmnisonicDatabaseFactory
import app.omnisonic.core.data.repository.SongRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TODO 8b (F-21): the `%album%` template value resolves through the
 * songs→albums link, keyed by song row id or by (providerId, externalId) —
 * never from a queue entry's unpopulated album external id. Room flows emit
 * on a real executor, so this suite collects on Dispatchers.IO under
 * runBlocking (the AutomaticRuleReactionTest pattern), never under runTest.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SongAlbumLinkTest : DatabaseTestBase() {

    private fun dbTest(block: suspend CoroutineScope.() -> Unit): Unit = runBlocking {
        db = OmnisonicDatabaseFactory(appContext).openInMemory()
        try {
            coroutineScope(block)
        } finally {
            db.close()
        }
    }

    private fun <T> collectOnIo(flow: Flow<T>): Pair<Job, ReceiveChannel<T>> {
        val channel = Channel<T>(Channel.UNLIMITED)
        val job = CoroutineScope(Dispatchers.IO).launch {
            flow.collect { channel.send(it) }
        }
        return job to channel
    }

    private suspend fun <T> awaitValue(channel: ReceiveChannel<T>): T =
        withTimeout(15_000) { channel.receive() }

    @Test
    fun `album title by song row id follows the songs to albums join`() = dbTest {
        newProvider(1)
        newAlbum(7, 1, title = "Neon Sky")
        val song = newSong(11, 1, albumId = 7)
        val (collector, received) = collectOnIo(songDao.observeAlbumTitleBySongRow(song.id))
        try {
            assertThat(awaitValue(received)).isEqualTo("Neon Sky")
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `album title by identity works without any queue-side album id`() = dbTest {
        newProvider(1)
        newAlbum(7, 1, title = "Neon Sky")
        newSong(11, 1, albumId = 7)
        val (collector, received) = collectOnIo(songDao.observeAlbumTitleByIdentity(1, "song-11"))
        try {
            assertThat(awaitValue(received)).isEqualTo("Neon Sky")
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `a song without an album link emits null`() = dbTest {
        newProvider(1)
        val song = newSong(11, 1, albumId = null)
        val (byRow, rowReceived) = collectOnIo(songDao.observeAlbumTitleBySongRow(song.id))
        val (byIdentity, identityReceived) = collectOnIo(songDao.observeAlbumTitleByIdentity(1, "song-11"))
        try {
            assertThat(awaitValue(rowReceived)).isNull()
            assertThat(awaitValue(identityReceived)).isNull()
        } finally {
            byRow.cancel()
            byIdentity.cancel()
        }
    }

    @Test
    fun `a dangling album link or a missing song row emits null`() = dbTest {
        newProvider(1)
        val dangling = newSong(11, 1, albumId = 99)
        val (byDangling, danglingReceived) = collectOnIo(songDao.observeAlbumTitleBySongRow(dangling.id))
        val (byMissingRow, missingRowReceived) = collectOnIo(songDao.observeAlbumTitleBySongRow(12345))
        val (byMissingIdentity, missingIdentityReceived) =
            collectOnIo(songDao.observeAlbumTitleByIdentity(1, "song-404"))
        try {
            assertThat(awaitValue(danglingReceived)).isNull()
            assertThat(awaitValue(missingRowReceived)).isNull()
            assertThat(awaitValue(missingIdentityReceived)).isNull()
        } finally {
            byDangling.cancel()
            byMissingRow.cancel()
            byMissingIdentity.cancel()
        }
    }

    @Test
    fun `an album rename re-emits through the song row query`() = dbTest {
        newProvider(1)
        val album = newAlbum(7, 1, title = "Neon Sky")
        val song = newSong(11, 1, albumId = 7)
        val (collector, received) = collectOnIo(songDao.observeAlbumTitleBySongRow(song.id))
        try {
            assertThat(awaitValue(received)).isEqualTo("Neon Sky")
            albumDao.upsert(album.copy(title = "Renamed"))
            assertThat(awaitValue(received)).isEqualTo("Renamed")
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `the repository delegates both album title flows`() = dbTest {
        newProvider(1)
        newAlbum(7, 1, title = "Neon Sky")
        val song = newSong(11, 1, albumId = 7)
        val repository = SongRepository(db)
        val (byRow, rowReceived) = collectOnIo(repository.observeAlbumTitleBySongRow(song.id))
        val (byIdentity, identityReceived) =
            collectOnIo(repository.observeAlbumTitleByIdentity(1, "song-11"))
        try {
            assertThat(awaitValue(rowReceived)).isEqualTo("Neon Sky")
            assertThat(awaitValue(identityReceived)).isEqualTo("Neon Sky")
        } finally {
            byRow.cancel()
            byIdentity.cancel()
        }
    }
}
