package app.omnisonic.feature.library.ui

import app.omnisonic.core.data.db.entity.SongEntity
import app.omnisonic.core.data.json.JsonText
import app.omnisonic.core.model.style.RowInfoField
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Row metadata formatting (UI spec 03): values stay compact and absent data never renders. */
class RowInfoFormatTest {

    private fun song(
        displayArtist: String? = "Artist",
        codec: String? = "flac",
        bitrateKbps: Int? = 320,
        sampleRate: Int? = 44100,
        filePath: String? = "/music/Album/01 Track.FLAC",
        year: Int? = 1998,
        genresJson: String? = JsonText.encodeStringList(listOf("Jazz", "Rock")),
        playCount: Int = 4,
        lastPlayed: Long? = 1_700_000_000_000L,
    ): SongEntity = SongEntity(
        id = 1,
        providerId = 1,
        title = "Track",
        displayArtist = displayArtist,
        codec = codec,
        bitrateKbps = bitrateKbps,
        sampleRate = sampleRate,
        filePath = filePath,
        year = year,
        genresJson = genresJson,
        playCount = playCount,
        lastPlayed = lastPlayed,
        updatedAt = 0,
    )

    @Test
    fun `every configured field formats its plain compact value in stored order`() {
        val target = song()

        assertThat(
            rowInfoValues(
                target,
                listOf(
                    RowInfoField.CODEC,
                    RowInfoField.BITRATE,
                    RowInfoField.SAMPLE_RATE,
                    RowInfoField.FILE_FORMAT,
                    RowInfoField.YEAR,
                    RowInfoField.GENRE,
                    RowInfoField.PLAY_COUNT,
                    RowInfoField.LAST_PLAYED,
                ),
            ),
        ).containsExactly(
            "FLAC",
            "320 kbps",
            "44.1 kHz",
            "FLAC",
            "1998",
            "Jazz, Rock",
            "4",
            formatPlayedAt(1_700_000_000_000L),
        ).inOrder()
    }

    @Test
    fun `sample rates drop a zero fraction and keep one decimal otherwise`() {
        assertThat(rowInfoValue(song(sampleRate = 48000), RowInfoField.SAMPLE_RATE))
            .isEqualTo("48 kHz")
        assertThat(rowInfoValue(song(sampleRate = 96000), RowInfoField.SAMPLE_RATE))
            .isEqualTo("96 kHz")
        assertThat(rowInfoValue(song(sampleRate = 44100), RowInfoField.SAMPLE_RATE))
            .isEqualTo("44.1 kHz")
    }

    @Test
    fun `absent blank and zero values are hidden`() {
        val empty = song(
            codec = "  ",
            bitrateKbps = 0,
            sampleRate = null,
            filePath = "no-extension",
            year = null,
            genresJson = JsonText.encodeStringList(listOf("  ")),
            playCount = 0,
            lastPlayed = null,
        )

        assertThat(rowInfoValues(empty, RowInfoField.entries)).isEmpty()
    }

    @Test
    fun `artist and metadata share one dot-separated line`() {
        val target = song()

        assertThat(songRowSubtitle(target, listOf(RowInfoField.CODEC, RowInfoField.BITRATE)))
            .isEqualTo("Artist · FLAC · 320 kbps")
        assertThat(songRowSubtitle(song(displayArtist = "  "), listOf(RowInfoField.YEAR)))
            .isEqualTo("1998")
        assertThat(songRowSubtitle(target, emptyList())).isEqualTo("Artist")
        assertThat(songRowSubtitle(song(displayArtist = null), emptyList())).isNull()
    }
}
