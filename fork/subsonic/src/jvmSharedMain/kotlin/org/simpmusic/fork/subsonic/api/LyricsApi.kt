package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.http.Transport
import org.simpmusic.fork.subsonic.http.params
import org.simpmusic.fork.subsonic.lyrics.SongLyrics
import org.simpmusic.fork.subsonic.lyrics.toSongLyrics

class LyricsApi internal constructor(private val transport: Transport) {
    /**
     * Every lyrics track of a song's file, the sung text first. `enhanced` asks for word timing
     * (`songLyrics` 2, Navidrome 0.63); an older server ignores it and sends lines.
     */
    suspend fun lyrics(songId: String): List<SongLyrics> =
        transport.call("getLyricsBySongId", params("id" to songId, "enhanced" to true)) { answer ->
            answer.lyricsList?.structuredLyrics.orEmpty().map { it.toSongLyrics() }.sortedBy { !it.isMain }
        }
}
