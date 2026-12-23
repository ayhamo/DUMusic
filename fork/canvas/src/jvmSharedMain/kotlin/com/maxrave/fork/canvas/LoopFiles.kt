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

    fun trim(maxBytes: Long) {
        var total = 0L
        videos().sortedByDescending { it.lastModified() }.forEach { video ->
            total += video.length()
            if (total > maxBytes) delete(video)
        }
    }

    private fun videos(): List<File> = folder.listFiles { file -> file.name.endsWith(".mp4") }.orEmpty().toList()

    private fun delete(video: File) {
        video.delete()
        notes(video).delete()
    }
}
