/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
