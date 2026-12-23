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
package com.maxrave.simpmusic.fork.spotify

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import java.awt.FileDialog
import java.awt.Frame
import java.awt.KeyboardFocusManager
import javax.swing.SwingUtilities

@Composable
internal actual fun historyFilePicker(onPicked: (List<String>) -> Unit): () -> Unit {
    val picked by rememberUpdatedState(onPicked)
    return {
        // Queued, not run in the click handler: the dialog blocks until it is closed.
        SwingUtilities.invokeLater {
            val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow as? Frame
            val dialog = FileDialog(owner, null, FileDialog.LOAD).apply { isMultipleMode = true }
            dialog.isVisible = true
            val files = dialog.files.map { it.absolutePath }
            dialog.dispose()
            if (files.isNotEmpty()) picked(files)
        }
    }
}
