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
import androidx.compose.runtime.remember
import org.simpmusic.fork.sources.device.usualMusicFolders
import java.awt.KeyboardFocusManager
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

@Composable
actual fun rememberDeviceMusic(): DeviceMusic =
    remember {
        object : DeviceMusic {
            override val startFolders = usualMusicFolders()

            override fun askPermission(onAnswer: (Boolean) -> Unit) = onAnswer(true)

            // AWT's own dialog, which the app uses for files, can't choose folders outside macOS.
            override fun chooseFolder(onChosen: (String) -> Unit) =
                SwingUtilities.invokeLater {
                    val chooser = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
                    val window = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
                    if (chooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) onChosen(chooser.selectedFile.absolutePath)
                }
        }
    }
