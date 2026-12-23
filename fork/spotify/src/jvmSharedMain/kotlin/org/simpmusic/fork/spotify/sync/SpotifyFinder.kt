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
        for ((index, song) in due.withIndex()) {
            if (index == limit) return Result(found, missing, unfinished = true)
            val results = try {
                api.search("${SongKey.name(song.title)} artist:${ArtistNames.main(song.artists.first().name)}")
            } catch (_: SpotifyException.Unavailable) {
                return Result(found, missing, unfinished = true) // not an answer, so nothing is noted as missing
            }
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
}
