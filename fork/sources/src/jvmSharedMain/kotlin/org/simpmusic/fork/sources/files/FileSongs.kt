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
package org.simpmusic.fork.sources.files

import org.simpmusic.fork.sources.library.SongLibrary
import org.simpmusic.fork.sources.model.FileFacts
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong

/** The song a file is, by its tags; what they don't say comes from its name. */
internal fun FileRecord.toSong(source: String): SourceSong {
    val tags = tags
    // A name is only believed when there is no title: "Artist - Title" in a tagged file's name adds nothing.
    val guess = if (tags?.title == null) guessFromName(path) else null
    val artists = tags?.artists.orEmpty().ifEmpty { listOfNotNull(guess?.artist) }
    val duration = tags?.durationMs
    return SourceSong(
        key = SourceKey(source, ItemKind.Song, path),
        title = tags?.title ?: guess?.title.orEmpty(),
        artists = artists.map { SongLibrary.credit(source, it) },
        album = tags?.album,
        albumKey = tags?.album?.let { SongLibrary.albumKey(source, it, tags.albumArtist ?: albumFolder(path)) },
        albumArtist = tags?.albumArtist,
        track = tags?.track ?: guess?.track,
        disc = tags?.disc ?: discOfFolder(path.folder()),
        year = tags?.year,
        genres = tags?.genres.orEmpty(),
        durationMs = duration,
        cover = coverItem(this)?.let { SourceKey(source, ItemKind.Cover, it) },
        file = FileFacts(
            sizeBytes = size,
            extension = path.extension(),
            bitRate = if (size != null && duration != null && duration > 0) (size * 8 / duration).toInt() else null,
            bitDepth = tags?.bitDepth,
            sampleRate = tags?.sampleRate,
        ),
        replayGainDb = tags?.replayGainDb,
        addedAtMs = modifiedMs,
    )
}

internal const val INSIDE = "in:"
internal const val BESIDE = "at:"

/** The picture inside the song file, else the one beside it. */
private fun coverItem(file: FileRecord): String? =
    if (file.tags?.hasPicture == true) INSIDE + file.path else file.cover?.let { BESIDE + it }
