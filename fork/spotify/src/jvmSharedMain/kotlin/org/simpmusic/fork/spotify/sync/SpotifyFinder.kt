package org.simpmusic.fork.spotify.sync

import org.simpmusic.fork.spotify.Time
import org.simpmusic.fork.spotify.developer.DeveloperApi
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.match.ArtistNames
import org.simpmusic.fork.spotify.match.Certainty
import org.simpmusic.fork.spotify.match.MatchJudge
import org.simpmusic.fork.spotify.match.SongKey
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.match.recording
import org.simpmusic.fork.spotify.model.YouTubeSong

/** Finds YouTube Music songs on Spotify. Only sure matches count. */
internal class SpotifyFinder(private val api: DeveloperApi, private val time: Time) {
    class Result(
        /** Video id to Spotify address. */
        val found: Map<String, String>,
        val notOnSpotify: Map<String, Long>,
        /** Some songs weren't asked about, for the limit or because Spotify failed. */
        val unfinished: Boolean,
    )

    suspend fun find(songs: List<YouTubeSong>, notOnSpotify: Map<String, Long>, limit: Int): Result {
        val due = songs.filter { song ->
            song.artists.isNotEmpty() && notOnSpotify[song.videoId].let { it == null || time.now() - it >= SongMatcher.RETRY_AFTER_MS }
        }
        val found = HashMap<String, String>()
        val missing = notOnSpotify.toMutableMap()
        for ((index, song) in due.withIndex()) {
            if (index == limit) return Result(found, missing, unfinished = true)
            val results = try {
                api.search("${SongKey.name(song.title)} artist:${ArtistNames.main(song.artists.first().name)}")
            } catch (_: SpotifyException.Unavailable) {
                return Result(found, missing, unfinished = true) // not an answer, so nothing is noted as missing
            }
            val verdict = MatchJudge.judge(song.recording(), results.map { it.recording() })
            if (verdict.certainty == Certainty.Sure) {
                found[song.videoId] = verdict.best!!.id
                missing -= song.videoId
            } else {
                missing[song.videoId] = time.now()
            }
        }
        return Result(found, missing, unfinished = false)
    }
}
