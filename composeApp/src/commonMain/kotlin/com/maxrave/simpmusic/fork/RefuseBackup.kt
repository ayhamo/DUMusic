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
        showToast(getString(Res.string.restore_other_version), ToastGravity.Bottom)
    }
}
