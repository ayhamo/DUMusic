/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.match

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.web.SpotifyLibrary

/** A row of an opened Spotify playlist. [match] is null for a song without an artist, which can't be looked up. */
data class MatchedSong(val song: SpotifySong, val match: SongMatch?)

/** Opens Spotify playlists, Liked Songs and mixes as lists the app can play. */
class MatchedPlaylist(private val library: SpotifyLibrary, private val matcher: SongMatcher) {
    /** Of a list that Spotify cut short, the songs that came are matched too, and then it fails. */
    fun open(playlistId: String): Flow<List<MatchedSong>> = flow {
        var cut: SpotifyException.CutShort? = null
        emitAll(matcher.matched(library.songs(playlistId) { cut = it }))
        cut?.let { throw it }
    }
}

/** First the rows as their [pages] arrive, with the matches already known; then again every few matches found. */
fun SongMatcher.matched(pages: Flow<List<SpotifySong>>): Flow<List<MatchedSong>> = flow {
    val songs = ArrayList<SpotifySong>()
    val keys = ArrayList<String>() // of the songs, in the same places; making one is slow
    val matches = HashMap<String, SongMatch>()
    fun rows() = songs.mapIndexed { at, song -> MatchedSong(song, matches[keys[at]]) }

    pages.collect { page ->
        val pageKeys = page.map(SongKey::of)
        songs += page
        keys += pageKeys
        remember(page)
        matches += get(pageKeys)
        emit(rows())
    }
    var unseen = 0
    findDue(keys, limit = Int.MAX_VALUE) { found ->
        matches[found.key] = found
        if (++unseen >= SHOW_EVERY) {
            unseen = 0
            emit(rows())
        }
    }
    if (unseen > 0) emit(rows())
}

private const val SHOW_EVERY = 5
