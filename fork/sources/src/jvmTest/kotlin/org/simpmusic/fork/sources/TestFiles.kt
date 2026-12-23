/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.RangeReader
import org.simpmusic.fork.sources.media.readAll
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** A second of sound with tags, made by ffmpeg; from `resources/audio`. */
fun audio(name: String): ByteArray =
    checkNotNull(MockServer::class.java.getResourceAsStream("/audio/$name")) { "no file $name" }.use { it.readBytes() }

fun inTemporaryFolder(test: suspend (File) -> Unit) {
    val folder = Files.createTempDirectory("sources").toFile()
    try {
        runBlocking { test(folder) }
    } finally {
        folder.deleteRecursively()
    }
}

fun File.put(path: String, bytes: ByteArray = ByteArray(0)): File = File(this, path).apply {
    parentFile.mkdirs()
    writeBytes(bytes)
}

fun RangeReader.bytes(): ByteArray = use { it.readAll(10_000_000) }

fun MediaLocation.readerBytes(): ByteArray = assertIs<MediaLocation.Reader>(this).open().bytes()

fun assertProblem(problem: Problem, action: suspend () -> Unit): SourceException {
    val failure = assertFailsWith<SourceException> { runBlocking { action() } }
    assertEquals(problem, failure.problem)
    return failure
}
