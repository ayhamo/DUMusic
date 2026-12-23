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
package org.simpmusic.fork.spotifyapp.store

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
        }

    override suspend fun put(matches: List<SongMatch>) = database.change {
        matches.forEach {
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

    private fun match(json: String) = StoreJson.decodeFromString(SongMatch.serializer(), json)
}
