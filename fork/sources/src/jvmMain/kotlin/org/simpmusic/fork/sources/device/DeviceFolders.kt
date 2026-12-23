/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.device

import org.simpmusic.fork.sources.DeviceSource
import org.simpmusic.fork.sources.files.FileSource
import java.io.File

/** The PC's own files, from the folders chosen in the account. For [org.simpmusic.fork.sources.Sources]. */
val deviceFolders = DeviceSource { account, indexFile ->
    val tree = LocalTree(account.folders)
    FileSource(account.info, tree, indexFile, changes = folderChanges(tree.roots))
}

/** A start for someone who hasn't chosen any: the Music folder, when there is one. */
fun usualMusicFolders(): List<String> =
    listOf(File(System.getProperty("fork.user.home") ?: System.getProperty("user.home"), "Music")).filter { it.isDirectory }.map { it.path }
