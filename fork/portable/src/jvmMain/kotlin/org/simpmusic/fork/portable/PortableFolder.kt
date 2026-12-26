/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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

    /** What the user starts, and what a link opens. make-portable.ps1 gives it this name. */
    val launcher = File(root, "DUMusic.exe")

    /** The build that was tried and did not start. It is not offered again. */
    val failedBuild: Int?
        get() = File(update, "failed.txt").takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull()

    /** The version before this one is still there, because this one has not started well yet. */
    val isOnTrial: Boolean
        get() = File(update, "old").isDirectory

    /** Tells the launcher, which is waiting for it after an update, that this version works. */
    fun confirmStarted() {
        if (isOnTrial) File(update, "started").writeText("")
    }

    companion object {
        /** Set by the launcher. The environment keeps a folder name in any script intact, a Java option does not. */
        private const val ROOT = "SIMPMUSIC_PORTABLE"

        /** Null in an installed app and in development. */
        val current: PortableFolder? = System.getenv(ROOT)?.takeIf { it.isNotBlank() }?.let { PortableFolder(File(it)) }

        /** Where [install] leaves the person's own folder. Core reads it by this name too. */
        private const val PERSON = "fork.user.home"

        /** The person's own folder. `user.home` is [data], or a folder beside an installed SimpMusic's. */
        val userHome: String
            get() = System.getProperty(PERSON) ?: System.getProperty("user.home")

        /** First thing in main: the app and its libraries keep their files under `user.home`. */
        fun install() {
            val home = System.getProperty("user.home")
            val person = System.getenv("USERPROFILE")?.takeIf { it.isNotBlank() } ?: home
            val own = homeFor(current, home, person) ?: return
            own.mkdirs()
            System.setProperty(PERSON, person)
            System.setProperty("user.home", own.absolutePath)
        }

        /** Null when someone gave the app another home on purpose. */
        internal fun homeFor(portable: PortableFolder?, home: String, person: String): File? =
            portable?.data ?: File(person, ".dumusic").takeIf { File(home) == File(person) }
    }
}
