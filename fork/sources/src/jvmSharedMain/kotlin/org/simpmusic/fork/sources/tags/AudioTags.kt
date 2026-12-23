/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
 */
package org.simpmusic.fork.sources.tags

import kotlinx.serialization.Serializable
import java.util.Locale

/** What a file says about its song. Kept between scans, so without the picture and lyrics themselves. */
@Serializable
internal data class AudioTags(
    val title: String? = null,
    val artists: List<String> = emptyList(),
    val album: String? = null,
    val albumArtist: String? = null,
    val track: Int? = null,
    val disc: Int? = null,
    val year: Int? = null,
    val genres: List<String> = emptyList(),
    val durationMs: Long? = null,
    val sampleRate: Int? = null,
    val bitDepth: Int? = null,
    val replayGainDb: Double? = null,
    val hasPicture: Boolean = false,
)

/** A picture found in a file; [load] reads it. */
internal class Picture(val isFrontCover: Boolean, val load: () -> ByteArray)

/**
 * Collects what a format's reader finds. Fields have the names of Vorbis comments (TITLE, ALBUMARTIST),
 * whatever the format itself calls them.
 */
internal class TagCollector {
    private val fields = HashMap<String, MutableList<String>>()
    private val pictures = mutableListOf<Picture>()
    var durationMs: Long? = null
    var sampleRate: Int? = null
    var bitDepth: Int? = null

    fun add(name: String, value: String) {
        val clean = value.trim { it.isWhitespace() || it == '\u0000' || it == '\uFEFF' }
        if (clean.isNotEmpty()) fields.getOrPut(name.uppercase(Locale.ROOT)) { mutableListOf() } += clean
    }

    fun add(picture: Picture) {
        pictures += picture
    }

    /** The front cover first; anything that isn't a picture an app can show is passed over. */
    fun picture(): ByteArray? = pictures.sortedByDescending { it.isFrontCover }
        .firstNotNullOfOrNull { found -> unlessDamaged(found.load)?.takeIf(::isImage) }

    /** The lyrics as written, those with word times first. */
    fun lyrics(): String? = first("WORD_LYRICS", "SYNCEDLYRICS", "LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS")

    fun tags() = AudioTags(
        title = first("TITLE"),
        artists = names("ARTISTS").ifEmpty { names("ARTIST") },
        album = first("ALBUM"),
        albumArtist = first("ALBUMARTIST", "ALBUM ARTIST"),
        track = first("TRACKNUMBER", "TRACK")?.leadingNumber(),
        disc = first("DISCNUMBER", "DISC")?.leadingNumber(),
        year = first("ORIGINALDATE", "DATE", "YEAR")?.let { YEAR.find(it)?.value?.toInt() },
        genres = names("GENRE").mapNotNull { it.replace(GENRE_NUMBER, "").trim().ifEmpty { null } },
        durationMs = durationMs?.takeIf { it > 0 },
        sampleRate = sampleRate?.takeIf { it > 0 },
        bitDepth = bitDepth?.takeIf { it > 0 },
        replayGainDb = (first("REPLAYGAIN_TRACK_GAIN") ?: first("REPLAYGAIN_ALBUM_GAIN"))?.let { DECIMAL.find(it)?.value?.toDoubleOrNull() },
        hasPicture = pictures.isNotEmpty(),
    )

    private fun first(vararg names: String): String? = names.firstNotNullOfOrNull { fields[it]?.first() }

    /** Several values, or one with semicolons. Not split at "/" or "&": AC/DC and Simon & Garfunkel are one name. */
    private fun names(field: String): List<String> =
        fields[field].orEmpty().flatMap { it.split(';', '\u0000') }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun String.leadingNumber(): Int? = takeWhile { it.isDigit() }.toIntOrNull()?.takeIf { it > 0 }

    private companion object {
        val YEAR = Regex("(1\\d|20)\\d\\d")
        val DECIMAL = Regex("[+-]?\\d+(\\.\\d+)?")

        /** ID3's old "(17)" or "(17)Rock". */
        val GENRE_NUMBER = Regex("^\\(\\d{1,3}\\)|^\\d{1,3}$")
    }
}

/** JPEG, PNG, WebP or GIF by its first bytes. */
internal fun isImage(bytes: ByteArray): Boolean {
    val head = String(bytes, 0, minOf(bytes.size, 12), Charsets.ISO_8859_1)
    return head.startsWith("\u00FF\u00D8\u00FF") || head.startsWith("\u0089PNG") || head.startsWith("GIF8") ||
        (head.startsWith("RIFF") && head.endsWith("WEBP"))
}
