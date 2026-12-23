package org.simpmusic.fork.spotify.match

import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.model.YouTubeSong

/**
 * One text per song: its name, main artist and version. The same song from a playlist, Liked Songs and the history gets
 * the same key and is looked up once; its live version gets another.
 */
object SongKey {
    fun of(title: String, artist: String): String {
        val parts = SongTitle(title)
        return listOf(parts.name, ArtistNames.plain(ArtistNames.main(artist)), parts.versions.sorted().joinToString("+")).joinToString("|")
    }

    fun of(song: SpotifySong): String = of(song.title, song.artists.firstOrNull().orEmpty())

    fun of(song: YouTubeSong): String = of(song.title, song.artists.firstOrNull()?.name.orEmpty())

    /** The name alone: the two kinds of history download may credit a different artist for one play. */
    fun name(title: String): String = SongTitle(title).name
}
