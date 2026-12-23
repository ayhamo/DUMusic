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
