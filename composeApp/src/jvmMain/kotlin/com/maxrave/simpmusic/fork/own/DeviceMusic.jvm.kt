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
