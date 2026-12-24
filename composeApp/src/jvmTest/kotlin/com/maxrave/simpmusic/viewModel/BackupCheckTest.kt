/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.viewModel

import com.maxrave.common.DB_NAME
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What is refused before a restore changes anything. */
class BackupCheckTest {
    /** A database of version 30, as far as the check looks, with [more] bytes that don't compress. */
    private fun backup(
        name: String = DB_NAME,
        more: Int = 200_000,
    ): ByteArray {
        val database = "SQLite format 3".encodeToByteArray().copyOf(64).also { it[63] = 30 } + Random(1).nextBytes(more)
        val file = ByteArrayOutputStream()
        ZipOutputStream(file).use {
            it.putNextEntry(ZipEntry("settings.preferences_pb"))
            it.write(1)
            it.putNextEntry(ZipEntry(name))
            it.write(database)
        }
        return file.toByteArray()
    }

    private fun refused(file: ByteArray) = holdsUnknownDatabase(file.inputStream())

    @Test
    fun aWholeBackupIsTaken() = assertFalse(refused(backup()))

    @Test
    fun halfAFileIsRefused() = assertTrue(refused(backup().let { it.copyOf(it.size / 2) }))

    @Test
    fun aDamagedFileIsRefused() = assertTrue(refused(backup().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }))

    @Test
    fun aFileThatIsNoBackupIsRefused() {
        assertTrue(refused(backup(name = "holiday.jpg")))
        assertTrue(refused(ByteArray(5_000) { 'a'.code.toByte() }))
        assertTrue(refused(ByteArray(0)))
    }
}
