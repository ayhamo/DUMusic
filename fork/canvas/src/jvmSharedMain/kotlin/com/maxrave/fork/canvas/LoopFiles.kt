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

import com.maxrave.domain.fork.ClipFraming
import java.io.File

/** The loops on disk: an MP4 per song and choice, and beside it a small text file saying what it is. */
internal class LoopFiles(
    private val folder: File,
) {
    private fun video(
        songId: String,
        choice: SongChoice,
    ): File {
        val key = choice.loopKey
        return File(folder, prefix(songId) + (if (key.isEmpty()) "" else Integer.toHexString(key.hashCode())) + ".mp4")
    }

    private fun prefix(songId: String) = songId.replace(Regex("[^A-Za-z0-9_-]"), "_") + "."

    private fun notes(video: File) = File(video.path.removeSuffix(".mp4") + ".txt")

    fun load(
        songId: String,
        choice: SongChoice,
    ): VideoLoop? {
        val video = video(songId, choice)
        if (!video.isFile) return null
        val lines = runCatching { notes(video).readLines() }.getOrDefault(emptyList())
        val startMs = lines.getOrNull(1)?.toLongOrNull() ?: return null
        video.setLastModified(System.currentTimeMillis()) // the least recently played go first
        return VideoLoop(
            path = video.toURI().toString() + lines.getOrNull(3).orEmpty(),
            videoId = lines[0],
            startMs = startMs,
            others = lines.getOrNull(2).orEmpty().split(',').mapNotNull { it.toLongOrNull() },
        )
    }

    fun save(
        songId: String,
        choice: SongChoice,
        clip: ByteArray,
        videoId: String,
        startMs: Long,
        others: List<Long>,
        framing: ClipFraming,
    ) {
        folder.mkdirs()
        val video = video(songId, choice)
        val part = File(video.path + ".part")
        try {
            part.writeBytes(clip)
            notes(video).writeText(listOf(videoId, startMs, others.joinToString(","), framing.fragment()).joinToString("\n"))
            video.delete()
            if (!part.renameTo(video)) throw java.io.IOException("the loop could not be saved")
        } finally {
            part.delete()
        }
    }

    /** A short-lived file for the frames to be read from. */
    fun <T> temporary(
        bytes: ByteArray,
        use: (File) -> T,
    ): T {
        folder.mkdirs()
        val file = File.createTempFile("look", ".tmp.mp4", folder)
        try {
            file.writeBytes(bytes)
            return use(file)
        } finally {
            file.delete()
        }
    }

    fun forget(
        songId: String,
        videoId: String,
    ) = videos()
        .filter { it.name.startsWith(prefix(songId)) && runCatching { notes(it).useLines { lines -> lines.first() } }.getOrNull() == videoId }
        .forEach(::delete)

    fun size(): Long = videos().sumOf { it.length() }

    /** [keep] is the path of a loop as [load] gave it. */
    fun trim(
        maxBytes: Long,
        keep: String? = null,
    ) {
        val kept = keep?.let { ClipFraming.withoutFraming(it) }
        var total = 0L
        videos().sortedByDescending { it.lastModified() }.forEach { video ->
            total += video.length()
            if (total > maxBytes && video.toURI().toString() != kept) delete(video)
        }
    }

    private fun videos(): List<File> = folder.listFiles { file -> file.name.endsWith(".mp4") }.orEmpty().toList()

    private fun delete(video: File) {
        // Windows doesn't delete a file that is being played. Its notes stay with it, or nobody would know the loop any more.
        if (video.delete() || !video.exists()) notes(video).delete()
    }
}
