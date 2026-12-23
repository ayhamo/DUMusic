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
package org.simpmusic.fork.ownmusic.play

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.simpmusic.fork.ownmusic.kept.FileFetcher
import org.simpmusic.fork.ownmusic.kept.KeptFiles
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import java.io.File

/** Fetches the next songs whole before their turn, so that a dead spot between two songs isn't heard. */
class LoadAhead(
    folder: File,
    private val fetcher: FileFetcher,
    private val scope: CoroutineScope,
    /** The user wants it, and there is a network to fetch with. */
    private val isOn: suspend () -> Boolean,
    private val quality: suspend (MusicSource) -> StreamQuality,
    private val isHere: (SourceKey) -> Boolean,
    private val sourceOf: suspend (SourceKey) -> MusicSource?,
) {
    private val files = KeptFiles(folder)
    private val running = HashMap<SourceKey, Job>()

    fun song(key: SourceKey): File? = files.findOnDisk(key)?.file

    /** Returns once song [id] is here, or when it isn't going to be: the player then loads it its own way. */
    suspend fun prepare(id: String) {
        val key = SourceKey.parse(id)?.takeIf { it.kind == ItemKind.Song } ?: return
        if (!isOn() || isHere(key)) return
        start(key).join()
    }

    /** Song [key] plays now and gets the connection for itself. */
    fun stop(key: SourceKey) {
        synchronized(running) { running.remove(key) }?.cancel()
    }

    /** For when a source is removed. The files don't say whose they are, and the others are soon here again. */
    fun clear() {
        synchronized(running) {
            running.values.forEach { it.cancel() }
            running.clear()
        }
        files.keepOnly(emptySet())
    }

    private fun start(key: SourceKey): Job = synchronized(running) {
        running.values.removeAll { !it.isActive }
        running.getOrPut(key) { scope.launch { fetch(key) } }
    }

    private suspend fun fetch(key: SourceKey) {
        try {
            val source = sourceOf(key) ?: return
            val quality = quality(source)
            val place = files.place(key, quality.toString(), null)
            if (files.findOnDisk(key)?.file == place) return
            val location = source.stream(key, quality)
            if (location is MediaLocation.Local) return
            fetcher.fetch(location, place, atMost = MAX_SONG)
            files.added(place)
            trim()
        } catch (_: SourceException) {
            // The player asks again when the song's turn comes, and says what is wrong if it still is.
        }
    }

    private fun trim() {
        var room = MAX_ALL
        val newest = files.all.value.entries.sortedByDescending { it.value.file.lastModified() }.take(MAX_SONGS)
        files.keepOnly(newest.takeWhile { room -= it.value.bytes; room >= 0 }.mapTo(HashSet()) { it.key })
    }

    private companion object {
        const val MAX_SONGS = 8
        const val MAX_SONG = 300L * 1024 * 1024
        const val MAX_ALL = 600L * 1024 * 1024
    }
}
