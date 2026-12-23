/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.own

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

private val PERMISSION =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
actual fun rememberDeviceMusic(): DeviceMusic {
    val context = LocalContext.current
    val waiting = remember { arrayOf<((Boolean) -> Unit)?>(null) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            waiting[0]?.invoke(granted)
            waiting[0] = null
        }
    return remember(context, launcher) {
        object : DeviceMusic {
            override val startFolders = null

            override fun askPermission(onAnswer: (Boolean) -> Unit) {
                if (ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED) return onAnswer(true)
                waiting[0] = onAnswer
                launcher.launch(PERMISSION)
            }

            override fun chooseFolder(onChosen: (String) -> Unit) = Unit
        }
    }
}
