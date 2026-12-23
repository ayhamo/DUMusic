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
