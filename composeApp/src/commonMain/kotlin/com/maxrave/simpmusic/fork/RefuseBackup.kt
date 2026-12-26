/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import com.maxrave.domain.repository.PlaybackPositionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import multiplatform.network.cmptoast.ToastGravity
import multiplatform.network.cmptoast.showToast
import org.jetbrains.compose.resources.getString
import org.koin.mp.KoinPlatform
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.restore_other_version

/** Ends a restore before it wrote anything, because this version can't open the backup's database. */
suspend fun refuseBackup() {
    // Paused for the restore, and turned on again only after an error: a restore that worked restarts the app.
    KoinPlatform.getKoin().get<PlaybackPositionRepository>().setSavingPaused(false)
    withContext(Dispatchers.Main) {
        val text = getString(Res.string.restore_other_version)
        showToast(text, ToastGravity.Bottom, duration = noticeDuration(text))
    }
}
