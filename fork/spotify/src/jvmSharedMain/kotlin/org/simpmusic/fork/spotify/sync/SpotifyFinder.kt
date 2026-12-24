/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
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

/** Finds YouTube Music songs on Spotify. Only sure matches of a known length count: they are written to an account. */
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
            song.artists.isNotEmpty() && song.title.isNotBlank() && song.durationMs > 0 &&
                notOnSpotify[song.videoId].let { it == null || time.now() - it >= SongMatcher.RETRY_AFTER_MS }
        }
        val found = HashMap<String, String>()
        val missing = notOnSpotify.toMutableMap()
        val refused = ArrayList<String>()
        for ((index, song) in due.withIndex()) {
            if (index == limit) return Result(found, missing, unfinished = true)
            val results = try {
                api.search("${SongKey.name(song.title)} artist:${ArtistNames.main(song.artists.first().name)}")
            } catch (_: SpotifyException.Unavailable) {
                return Result(found, missing, unfinished = true) // not an answer, so nothing is noted as missing
            } catch (e: SpotifyException) {
                if (e !is SpotifyException.UnknownAnswer && e !is SpotifyException.NotFound) throw e
                // One such answer is about the song. Several in a row are about Spotify, and say nothing of the songs.
                refused += song.videoId
                if (refused.size == MOST_REFUSED) return Result(found, missing - refused.toSet(), unfinished = true)
                missing[song.videoId] = time.now()
                continue
            }
            refused.clear()
            val verdict = MatchJudge.judge(song.recording(), results.map { it.recording() })
            val best = verdict.best
            if (verdict.certainty == Certainty.Sure && best != null && best.durationMs > 0) {
                found[song.videoId] = best.id
                missing -= song.videoId
            } else {
                missing[song.videoId] = time.now()
            }
        }
        return Result(found, missing, unfinished = false)
    }

    private companion object {
        const val MOST_REFUSED = 5
    }
}
