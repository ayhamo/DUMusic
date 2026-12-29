/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.history

import kotlinx.serialization.Serializable
import org.simpmusic.fork.spotify.match.SongKey
import java.security.MessageDigest

/** A play from the download, kept for good: to notice it when it is imported again, and until its song is found. */
@Serializable
data class ImportedPlay(
    /** The same for the same play in every download. Also the play's `syncId` in SimpMusic's statistics. */
    val id: String,
    /** From [SongKey], for the song's match. */
    val songKey: String,
    /** The song's bare name, to compare plays from the two kinds of download. */
    val nameKey: String,
    val endedAtMs: Long,
    val playedMs: Long,
    /** [endedAtMs] is to the second (extended history) and not to the minute (account data). */
    val toTheSecond: Boolean,
    val state: State = State.Waiting,
) {
    enum class State {
        /** Its song isn't found yet. */
        Waiting,

        /** In the statistics. */
        Counted,

        /** Its song is found, but SimpMusic doesn't count plays this short. */
        TooShort,
    }

    internal companion object {
        private const val HEX = "0123456789abcdef"

        /** [name] and [songKey] are what [SongKey] makes of the play's title and artist. */
        fun of(play: HistoryPlay, name: String, songKey: String) = ImportedPlay(
            id = id(name, play),
            songKey = songKey,
            nameKey = name,
            endedAtMs = play.endedAtMs,
            playedMs = play.playedMs,
            toTheSecond = play.kind == HistoryKind.Extended,
        )

        /** Without the artist and Spotify's address, which can differ between downloads. */
        private fun id(name: String, play: HistoryPlay): String {
            val hash = MessageDigest.getInstance("SHA-256").digest("$name|${play.endedAtMs}|${play.playedMs}".toByteArray())
            val text = StringBuilder(40).append("spotify-")
            for (i in 0 until 16) {
                val byte = hash[i].toInt() and 0xff
                text.append(HEX[byte ushr 4]).append(HEX[byte and 15])
            }
            return text.toString()
        }
    }
}

/** Where imported plays are kept. A table with [ImportedPlay.id] as its key and an index on time and song key fits. */
interface ImportedPlayStore {
    suspend fun between(fromMs: Long, toMs: Long): List<ImportedPlay>

    suspend fun ofSong(songKey: String): List<ImportedPlay>

    /** Adds or replaces, all of them or none. */
    suspend fun put(plays: List<ImportedPlay>)

    /** The songs of [ImportedPlay.State.Waiting] plays, with how many plays each has. */
    suspend fun waitingSongs(): Map<String, Int>
}
