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
// Written for DUMusic in 2026 with code from SimpMusic.
package com.maxrave.domain.fork

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import com.maxrave.domain.repository.SongRepository
import com.maxrave.domain.utils.toTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext

/** The user's transitions as files, and the songs of an imported file. */
class MixFiles(private val songs: SongRepository) {
    /** ASKS: the user is asked about the mixes the file changes. FAILED: they couldn't be saved. */
    enum class State { REFUSED, ASKS, SAVED, FAILED }

    class Imported(val file: MixImport, val state: State)

    /** Reads a file and saves its mixes when there is nothing to ask. Null when it can't be read. */
    suspend fun import(text: suspend () -> String): Imported? {
        val file = withContext(Dispatchers.IO) { runCatching { MixLibrary.instance?.read(text()) }.getOrNull() } ?: return null
        return when {
            file.refused != null -> Imported(file, State.REFUSED)
            file.changes.isNotEmpty() -> Imported(file, State.ASKS)
            else -> save(file, replace = false)
        }
    }

    suspend fun save(file: MixImport, replace: Boolean): Imported {
        val saved = withContext(Dispatchers.IO) { runCatching { MixLibrary.instance?.save(file, replace) }.isSuccess }
        return Imported(file, if (saved) State.SAVED else State.FAILED)
    }

    /** Hands all saved mixes, or only [pair]'s, to [write]. False when there are none; null when they can't be written. */
    suspend fun export(pair: SongPair? = null, write: suspend (String) -> Unit): Boolean? =
        withContext(Dispatchers.IO) {
            runCatching {
                val text = MixLibrary.instance?.export(pair) { id -> songs.getSongById(id).firstOrNull()?.let { it.title to it.artistName.orEmpty().joinToString() } }
                text?.let { write(it) } != null
            }.getOrNull()
        }

    /** The songs the file mixes, in its order. */
    suspend fun tracks(file: MixImport): List<Track> =
        withContext(Dispatchers.IO) { file.songs.map { songs.getSongById(it.videoId).firstOrNull()?.toTrack() ?: it.toTrack() } }

    private fun MixSong.toTrack() =
        Track(
            album = null,
            artists = artist?.let { listOf(Artist(null, it)) },
            duration = null,
            durationSeconds = null,
            isAvailable = true,
            isExplicit = false,
            likeStatus = null,
            thumbnails = listOf(Thumbnail(360, "https://i.ytimg.com/vi/$videoId/hqdefault.jpg", 480)),
            title = title ?: videoId,
            videoId = videoId,
            videoType = null,
            category = null,
            feedbackTokens = null,
            resultType = null,
        )
}
