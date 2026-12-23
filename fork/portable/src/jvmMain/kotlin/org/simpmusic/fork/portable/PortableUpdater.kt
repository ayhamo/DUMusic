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

package org.simpmusic.fork.portable

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Finds a newer release at [address], checks it and unpacks it for the next start. The launcher does the
 * replacing, before the app runs, so no file is in use. Blocking: call it off the UI thread.
 */
class PortableUpdater(
    private val folder: PortableFolder,
    private val address: String,
    private val build: Int,
) {
    /** Null when this is the newest version, or the newest one was tried and did not start. */
    fun newer(): Release? {
        val release = Release.parse(open(URI(address)) { it.readNBytes(MANIFEST_BYTES).decodeToString() })
        return release.takeIf { it.build > build && it.build != folder.failedBuild }
    }

    fun isWaiting(release: Release): Boolean = buildOf(folder.new) == release.build

    /** Nothing reaches [PortableFolder.new] before the whole download has been checked. */
    fun fetch(
        release: Release,
        onProgress: (percent: Int) -> Unit = {},
    ) {
        val zip = File(folder.update, "download.zip")
        val unpacked = File(folder.update, "unpacked")
        folder.update.mkdirs()
        try {
            download(release, zip, onProgress)
            unpacked.deleteRecursively()
            unpack(zip, unpacked)
            if (NEEDED.any { !File(unpacked, it).isFile } || buildOf(unpacked) != release.build) throw IOException("The update is incomplete")
            if (folder.new.exists() && !folder.new.deleteRecursively()) throw IOException("The earlier update could not be removed")
            Files.move(unpacked.toPath(), folder.new.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            zip.delete()
            unpacked.deleteRecursively()
        }
    }

    private fun download(
        release: Release,
        to: File,
        onProgress: (percent: Int) -> Unit,
    ) {
        val hash = MessageDigest.getInstance("SHA-256")
        var size = 0L
        open(URI(address).resolve(release.file)) { input ->
            to.outputStream().use { output ->
                val buffer = ByteArray(BUFFER_BYTES)
                var shown = -1
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    size += read
                    if (size > release.size) break
                    hash.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                    val percent = (size * 100 / release.size).toInt()
                    if (percent != shown) onProgress(percent.also { shown = it })
                }
            }
        }
        val sha256 = hash.digest().joinToString("") { "%02x".format(it) }
        if (size != release.size || !sha256.equals(release.sha256, ignoreCase = true)) throw IOException("The download is not the released file")
    }

    /** Only `app/` is taken: the launcher and the user's data are never part of an update. */
    private fun unpack(
        zip: File,
        to: File,
    ) {
        val inside = to.canonicalFile.toPath()
        ZipInputStream(zip.inputStream().buffered()).use { entries ->
            generateSequence { entries.nextEntry }.filter { it.name.startsWith(PROGRAM) && !it.isDirectory }.forEach { entry ->
                val file = File(to, entry.name.removePrefix(PROGRAM)).canonicalFile
                if (!file.toPath().startsWith(inside)) throw IOException("The update has a file outside its folder")
                file.parentFile.mkdirs()
                file.outputStream().use(entries::copyTo)
            }
        }
    }

    private fun buildOf(program: File): Int? = File(program, "build.txt").takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull()

    private fun <T> open(
        uri: URI,
        read: (InputStream) -> T,
    ): T {
        // The checksum comes from the same place as the file, so it is worth what the connection is worth.
        if (uri.scheme != "https" && uri.host != "127.0.0.1") throw IOException("Updates need https")
        val connection = uri.toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("The update server answered ${connection.responseCode}")
            return connection.inputStream.use(read)
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val PROGRAM = "app/"
        val NEEDED = listOf("build.txt", "java.args", "runtime/bin/javaw.exe")
        const val MANIFEST_BYTES = 64 * 1024
        const val BUFFER_BYTES = 64 * 1024
        const val TIMEOUT_MS = 30_000
    }
}
