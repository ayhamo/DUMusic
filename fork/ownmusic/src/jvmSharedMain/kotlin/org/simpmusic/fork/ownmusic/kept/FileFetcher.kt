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
package org.simpmusic.fork.ownmusic.kept

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.media.LocationOpener
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.OpenedBytes
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Brings a file here whole or not at all. */
class FileFetcher(
    private val opener: LocationOpener,
    private val roomLeft: (File) -> Long = File::getUsableSpace,
) {
    /** Until everything was read and checked, the bytes lie in a `.part` file beside [target]. */
    suspend fun fetch(location: MediaLocation, target: File, atMost: Long = Long.MAX_VALUE) = runInterruptible(Dispatchers.IO) {
        val part = File(target.path + KeptFiles.PART)
        try {
            opener.open(location).use { opened -> write(opened, part, atMost) }
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: SourceException) {
            throw e
        } catch (e: IOException) {
            if (Thread.currentThread().isInterrupted) throw e
            throw SourceException(Problem.Server, "The file couldn't be saved on this device", e.javaClass.simpleName)
        } finally {
            part.delete()
        }
    }

    private fun write(opened: OpenedBytes, part: File, atMost: Long) {
        val length = opened.length
        if (opened.type?.let(::isText) == true) throw notAFile()
        if (length != null && length > atMost) throw SourceException(Problem.Space, "The file is too large")
        if (roomLeft(part.absoluteFile.parentFile) < (length ?: 0) + RESERVE) {
            throw SourceException(Problem.Space, "There isn't enough room left on this device")
        }
        var written = 0L
        FileOutputStream(part).use { output ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                if (Thread.interrupted()) throw InterruptedException()
                val read = opened.input.read(buffer)
                if (read < 0) break
                if (written == 0L && read > 0 && looksLikeText(buffer, read)) throw notAFile()
                output.write(buffer, 0, read)
                written += read
                if (written > atMost) throw SourceException(Problem.Space, "The file is too large")
            }
            output.fd.sync()
        }
        if (written == 0L || (length != null && written != length)) {
            throw SourceException(Problem.Server, "The server didn't send the whole file")
        }
    }

    /** A server's error page or message, sent as if it were the song. */
    private fun isText(type: String) = TEXT.any { it in type.lowercase() }

    private fun looksLikeText(bytes: ByteArray, count: Int): Boolean {
        val start = (0 until count).firstOrNull { bytes[it].toInt().toChar() !in " \t\r\n" } ?: return true
        return bytes[start] == '<'.code.toByte() || bytes[start] == '{'.code.toByte()
    }

    private fun notAFile() = SourceException(Problem.Server, "The server sent a message instead of the file")

    private companion object {
        /** Never fills the device up completely. */
        const val RESERVE = 200L * 1024 * 1024
        val TEXT = listOf("text/", "json", "xml", "html")
    }
}
