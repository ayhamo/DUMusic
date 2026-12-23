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
