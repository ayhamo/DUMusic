/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.own

import androidx.compose.runtime.Composable

/** What a platform needs before it can show the device's own music. */
interface DeviceMusic {
    /** Folders to start with where the user chooses them (a PC); null where the system has one library for all (Android). */
    val startFolders: List<String>?

    /** Asks for the permission to read music, where there is one, and answers once. */
    fun askPermission(onAnswer: (Boolean) -> Unit)

    fun chooseFolder(onChosen: (String) -> Unit)
}

@Composable
expect fun rememberDeviceMusic(): DeviceMusic
