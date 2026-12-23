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
package org.simpmusic.fork.spotify.developer

import kotlinx.serialization.json.JsonObject
import org.simpmusic.fork.spotify.http.bool
import org.simpmusic.fork.spotify.http.long
import org.simpmusic.fork.spotify.http.obj
import org.simpmusic.fork.spotify.http.objects
import org.simpmusic.fork.spotify.http.text
import org.simpmusic.fork.spotify.model.SpotifyPlaylist
import org.simpmusic.fork.spotify.model.SpotifySong
import java.time.Instant

internal object DeveloperAnswers {
    /** Null for episodes, the user's own files and what can't be read. A song without a name is still in the list. */
    fun song(track: JsonObject?, addedAt: String?): SpotifySong? {
        val uri = track?.text("uri")?.takeIf { it.startsWith("spotify:track:") } ?: return null
        val album = track.obj("album")
        return SpotifySong(
            uri = uri,
            title = track.text("name").orEmpty(),
            artists = track.objects("artists").mapNotNull { it.text("name") },
            album = album?.text("name"),
            durationMs = track.long("duration_ms") ?: 0,
            isrc = track.obj("external_ids")?.text("isrc")?.uppercase(),
            explicit = track.bool("explicit") ?: false,
            imageUrl = album?.objects("images")?.firstOrNull()?.text("url"),
            addedAtMs = addedAt?.let(::timeMs) ?: 0,
        )
    }

    /** An episode or one of the user's own files, so no song is lost by leaving it out. */
    fun isNoSong(track: JsonObject?): Boolean {
        val uri = track?.text("uri").orEmpty()
        return track?.bool("is_local") == true || track?.text("type") == "episode" ||
            uri.startsWith("spotify:episode:") || uri.startsWith("spotify:local:")
    }

    fun playlist(playlist: JsonObject): SpotifyPlaylist? {
        val owner = playlist.obj("owner")
        return SpotifyPlaylist(
            id = playlist.text("id") ?: return null,
            name = playlist.text("name").orEmpty(),
            ownerId = owner?.text("id"),
            ownerName = owner?.text("display_name"),
            imageUrl = playlist.objects("images").firstOrNull()?.text("url"),
            collaborative = playlist.bool("collaborative") ?: false,
        )
    }

    private fun timeMs(text: String): Long? = runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
}
