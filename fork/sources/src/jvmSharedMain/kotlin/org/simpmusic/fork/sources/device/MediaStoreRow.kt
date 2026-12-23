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
package org.simpmusic.fork.sources.device

import org.simpmusic.fork.sources.files.albumFolder
import org.simpmusic.fork.sources.files.extension
import org.simpmusic.fork.sources.files.guessFromName
import org.simpmusic.fork.sources.library.SongLibrary
import org.simpmusic.fork.sources.model.FileFacts
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong

/** A song as Android's media library lists it. Its [id] changes when the library is rebuilt, its [path] doesn't. */
internal data class MediaStoreRow(
    val id: Long,
    val path: String,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    /** 2005 is track 5 of disc 2. */
    val track: Int? = null,
    val year: Int? = null,
    val genre: String? = null,
    val durationMs: Long? = null,
    val sizeBytes: Long? = null,
    val bitRate: Int? = null,
    val modifiedSeconds: Long? = null,
) {
    /** Voice notes and message sounds count as music in some folders. A length that isn't known is no reason to leave a song out. */
    val isLongEnough: Boolean get() = durationMs.known() == null || durationMs!! >= SHORTEST_MS

    fun toSong(source: String): SourceSong {
        val name = path.substringAfterLast('/')
        // Without a title tag Android gives the file's name.
        val guess = if (title.known() == null || title == name.substringBeforeLast('.')) guessFromName(path) else null
        val album = album.known()
        return SourceSong(
            key = SourceKey(source, ItemKind.Song, path),
            title = guess?.title ?: title!!,
            artists = listOfNotNull(artist.known() ?: guess?.artist).map { SongLibrary.credit(source, it) },
            album = album,
            albumKey = album?.let { SongLibrary.albumKey(source, it, albumArtist.known() ?: albumFolder(path)) },
            albumArtist = albumArtist.known(),
            track = track?.mod(1000)?.takeIf { it > 0 } ?: guess?.track,
            disc = track?.div(1000)?.takeIf { it > 0 },
            year = year?.takeIf { it > 0 },
            genres = listOfNotNull(genre.known()),
            durationMs = durationMs.known(),
            cover = SourceKey(source, ItemKind.Cover, path),
            file = FileFacts(sizeBytes.known(), path.extension(), bitRate?.takeIf { it > 0 }?.div(1000)),
            addedAtMs = modifiedSeconds?.times(1000),
        )
    }

    private fun String?.known(): String? = this?.trim()?.takeIf { it.isNotEmpty() && it != "<unknown>" }

    private fun Long?.known(): Long? = this?.takeIf { it > 0 }

    private companion object {
        const val SHORTEST_MS = 30_000
    }
}
