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
package com.maxrave.fork.canvas

/** The searches for one song, each sent once. Videos the listener turned away never come back. */
internal class VideoSearch(
    private val song: LoopSong,
    private val rejected: Set<String>,
    private val search: (String) -> List<VideoHit>,
) {
    private val artists = VideoMatch.artists(song.artist)
    private val lengthSec = Math.round(song.durationMs / 1000.0)
    private val answers = HashMap<String, List<VideoHit>>()
    private val plain = "${song.title} ${artists.firstOrNull()}"
    private val official = "$plain official video"
    private val possible = song.title.isNotBlank() && artists.isNotEmpty()

    fun first(): VideoHit? = if (possible) matches(plain).firstOrNull() ?: matches(official).firstOrNull() else null

    fun others(): List<VideoHit> = if (possible) matches(official) else emptyList()

    fun lyricVideo(): VideoHit? = if (possible) match((answer(plain) + answer(official)).distinctBy { it.id }, lyrics = true).firstOrNull() else null

    private fun answer(query: String) = answers.getOrPut(query) { search(query) }

    private fun matches(query: String) = match(answer(query))

    private fun match(
        videos: List<VideoHit>,
        lyrics: Boolean = false,
    ) = VideoMatch.candidates(song.title, artists, lengthSec, videos, lyrics).filter { it.id !in rejected }
}
