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
package org.simpmusic.fork.ownmusic.resume

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.simpmusic.fork.sources.files.replaceWith
import org.simpmusic.fork.sources.model.SavedPlace
import org.simpmusic.fork.sources.model.SourceKey
import java.io.File
import java.io.IOException

/** Remembers in [file] which saved queues are this device's own, and which one the user said no to. */
internal class ContinueMemory(private val file: File) {
    @Serializable
    private data class Place(val song: SourceKey, val positionMs: Long)

    @Serializable
    private data class Content(val saved: Map<String, Place> = emptyMap(), val refused: Set<SourceKey> = emptySet(), val refusedAtMs: Long = 0)

    private var content = load()

    @Synchronized
    fun saved(part: ServerPart) = change(content.copy(saved = content.saved + (part.source to Place(part.current, part.positionMs))))

    /** The server may leave out deleted songs, so only the place is compared. */
    @Synchronized
    fun isOurs(place: SavedPlace): Boolean {
        val song = place.songs[place.index].key
        return content.saved[song.source] == Place(song, place.positionMs)
    }

    @Synchronized
    fun refuse(place: SavedPlace, nowMs: Long) = change(content.copy(refused = place.songs.map { it.key }.toSet(), refusedAtMs = nowMs))

    /** Also when the other device has played on in the same queue since. */
    @Synchronized
    fun isRefused(place: SavedPlace, nowMs: Long): Boolean =
        nowMs - content.refusedAtMs in 0..REFUSED_MS && place.songs.count { it.key in content.refused } * 2 > place.songs.size

    private fun change(new: Content) {
        if (new == content) return
        content = new
        try {
            file.replaceWith(Json.encodeToString(Content.serializer(), new))
        } catch (_: IOException) {
            // Only forgotten at the next start: then the user may be asked once more.
        }
    }

    private fun load(): Content = try {
        if (file.exists()) Json.decodeFromString(Content.serializer(), file.readText()) else Content()
    } catch (_: SerializationException) {
        Content()
    } catch (_: IllegalArgumentException) {
        Content()
    } catch (_: IOException) {
        Content()
    }

    private companion object {
        const val REFUSED_MS = 12L * 60 * 60 * 1000
    }
}
