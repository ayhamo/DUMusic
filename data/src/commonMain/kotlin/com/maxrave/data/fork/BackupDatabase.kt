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

package com.maxrave.data.fork

import com.maxrave.data.db.MUSIC_DATABASE_VERSION

/** SimpMusic's last database version before ours. From the next one on, its numbers and ours mean different tables. */
private const val LAST_SHARED_VERSION = 35

private const val SAVED_QUEUE_VERSION = 37

/** The part of an SQLite file read here: its name at the start, its user_version at 60. */
private const val HEADER_BYTES = 64
private const val VERSION_AT = 60
private const val SQLITE = "SQLite format 3"

/**
 * Whether this version can open the database in a backup: one that is not ours or is newer would replace
 * the user's library and then stop the app at every start. [read] fills the buffer and returns how many
 * bytes it got, or -1 at the end, as InputStream.read does.
 */
fun canOpenBackupDatabase(read: (ByteArray) -> Int): Boolean {
    val buffer = ByteArray(64 * 1024)
    var part = ByteArray(0)
    while (part.size < HEADER_BYTES) {
        val count = read(buffer)
        if (count < 0) return false
        part += buffer.copyOf(count)
    }
    if (part.decodeToString(0, SQLITE.length) != SQLITE) return false
    val version = (0..3).fold(0) { value, at -> (value shl 8) or (part[VERSION_AT + at].toInt() and 0xff) }
    if (version in 0..LAST_SHARED_VERSION) return true
    if (version !in 0..MUSIC_DATABASE_VERSION) return false

    // SQLite keeps each table's CREATE statement as text.
    val missing = mutableListOf(createdTable("lyrics_song_offset"))
    if (version >= SAVED_QUEUE_VERSION) missing.add(createdTable("saved_queue"))
    val overlap = missing.maxOf { it.size } - 1
    while (true) {
        missing.removeAll { part.holds(it) }
        if (missing.isEmpty()) return true
        val count = read(buffer)
        if (count < 0) return false
        // A name can lie across two parts.
        part = part.copyOfRange(maxOf(0, part.size - overlap), part.size) + buffer.copyOf(count)
    }
}

private fun createdTable(name: String) = "CREATE TABLE `$name`".encodeToByteArray()

private fun ByteArray.holds(text: ByteArray): Boolean {
    for (start in 0..size - text.size) {
        var same = 0
        while (same < text.size && this[start + same] == text[same]) same++
        if (same == text.size) return true
    }
    return false
}
