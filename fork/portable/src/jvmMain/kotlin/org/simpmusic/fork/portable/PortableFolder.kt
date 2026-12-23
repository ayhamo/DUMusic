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

/**
 * The portable app's folder. `windows/Launcher.cs` starts the app and shares this layout:
 *
 * - `app/`: the program. An update replaces it as a whole.
 * - `data/`: everything the user has. An update never replaces it.
 * - `update/`: a downloaded version waiting for the next start (`new`), the one it replaced (`old`) until
 *   the new one has started, and `failed.txt`, the build that did not.
 */
class PortableFolder(
    val root: File,
) {
    val data = File(root, "data")
    val update = File(root, "update")
    val new = File(update, "new")

    /** The build that was tried and did not start. It is not offered again. */
    val failedBuild: Int?
        get() = File(update, "failed.txt").takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull()

    /** Tells the launcher, which is waiting for it after an update, that this version works. */
    fun confirmStarted() {
        if (File(update, "old").isDirectory) File(update, "started").writeText("")
    }

    companion object {
        /** Set by the launcher. The environment keeps a folder name in any script intact, a Java option does not. */
        private const val ROOT = "SIMPMUSIC_PORTABLE"

        /** Null in an installed app and in development. */
        val current: PortableFolder? = System.getenv(ROOT)?.takeIf { it.isNotBlank() }?.let { PortableFolder(File(it)) }

        /** The Windows user's own folder. In the portable app `user.home` is [data]. */
        val userHome: String
            get() = System.getenv("USERPROFILE")?.takeIf { current != null && it.isNotBlank() } ?: System.getProperty("user.home")

        /** First thing in main: the app and its libraries keep their files under `user.home`. */
        fun install() {
            val folder = current ?: return
            folder.data.mkdirs()
            System.setProperty("user.home", folder.data.absolutePath)
        }
    }
}
