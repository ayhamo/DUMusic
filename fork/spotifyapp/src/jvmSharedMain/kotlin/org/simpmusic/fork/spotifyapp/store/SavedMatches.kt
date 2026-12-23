/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.store

import com.maxrave.domain.fork.KnownIsrcs
import org.simpmusic.fork.spotify.match.Certainty
import org.simpmusic.fork.spotify.match.MatchStore
import org.simpmusic.fork.spotify.match.SongMatch

class SavedMatches(private val database: SpotifyDatabase) : MatchStore {
    override suspend fun get(keys: Collection<String>): List<SongMatch> =
        if (keys.isEmpty()) {
            emptyList()
        } else {
            database.read { query("SELECT json FROM song_match WHERE songKey IN (${marks(keys.size)})", *keys.toTypedArray()) { it.getText(0) } }
                .map(::match)
                .onEach(::learn)
        }

    override suspend fun put(matches: List<SongMatch>) = database.change {
        matches.forEach {
            learn(it)
            run(
                "INSERT OR REPLACE INTO song_match (songKey, certainty, json) VALUES (?, ?, ?)",
                it.key,
                it.certainty.name,
                StoreJson.encodeToString(SongMatch.serializer(), it),
            )
        }
    }

    override suspend fun withCertainty(certainty: Certainty): List<SongMatch> =
        database.read { query("SELECT json FROM song_match WHERE certainty = ? ORDER BY songKey", certainty.name) { it.getText(0) } }.map(::match)

    /** Spotify names the recording. The user's own choice may be another one, such as a live take. */
    private fun learn(match: SongMatch) {
        if (match.certainty == Certainty.Sure && !match.chosenByUser) KnownIsrcs.learn(match.song?.videoId, match.isrc)
    }

    private fun match(json: String) = StoreJson.decodeFromString(SongMatch.serializer(), json)
}
