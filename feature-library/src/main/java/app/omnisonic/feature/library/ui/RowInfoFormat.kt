package app.omnisonic.feature.library.ui

import app.omnisonic.core.data.db.entity.SongEntity
import app.omnisonic.core.data.json.JsonText
import app.omnisonic.core.model.style.RowInfoField
import java.util.Locale

/**
 * Formats the configured row metadata fields for one song row. Missing or
 * blank data is skipped, never shown as placeholder text, and the fields keep
 * the order the style stores.
 */
internal fun rowInfoValues(song: SongEntity, fields: List<RowInfoField>): List<String> =
    fields.mapNotNull { field -> rowInfoValue(song, field) }

internal fun rowInfoValue(song: SongEntity, field: RowInfoField): String? = when (field) {
    RowInfoField.CODEC -> song.codec?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT)
    RowInfoField.BITRATE -> song.bitrateKbps
        ?.takeIf { it > 0 }
        ?.let { "$it kbps" }

    RowInfoField.SAMPLE_RATE -> song.sampleRate
        ?.takeIf { it > 0 }
        ?.let(::formatSampleRate)

    RowInfoField.FILE_FORMAT -> song.filePath
        ?.substringAfterLast('/')
        ?.substringAfterLast('\\')
        ?.substringAfterLast('.', missingDelimiterValue = "")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.uppercase(Locale.ROOT)

    RowInfoField.YEAR -> song.year?.takeIf { it > 0 }?.toString()
    RowInfoField.GENRE -> JsonText.decodeStringList(song.genresJson)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .joinToString(", ")
        .takeIf { it.isNotEmpty() }

    RowInfoField.PLAY_COUNT -> song.playCount.takeIf { it > 0 }?.toString()
    RowInfoField.LAST_PLAYED -> song.lastPlayed?.let(::formatPlayedAt)
}

/** Artist and metadata share the existing secondary line, joined by a middle dot. */
internal fun songRowSubtitle(song: SongEntity, fields: List<RowInfoField>): String? {
    val parts = buildList {
        song.displayArtist?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        addAll(rowInfoValues(song, fields))
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

private fun formatSampleRate(sampleRate: Int): String {
    val khz = sampleRate / 1000.0
    return if (khz == khz.toLong().toDouble()) {
        "${khz.toLong()} kHz"
    } else {
        String.format(Locale.ROOT, "%.1f kHz", khz)
    }
}
