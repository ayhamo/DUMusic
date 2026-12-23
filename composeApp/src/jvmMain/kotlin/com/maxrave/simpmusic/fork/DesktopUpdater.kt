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

import com.maxrave.domain.fork.ForkPrefs
import com.maxrave.domain.fork.forkSwitch
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.logger.Logger
import com.maxrave.simpmusic.BuildKonfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.dsl.module
import org.simpmusic.fork.portable.PortableFolder
import org.simpmusic.fork.portable.PortableUpdater

class DesktopUpdater(
    private val updater: PortableUpdater,
) : ForkUpdater {
    override val state = MutableStateFlow<ForkUpdateState>(ForkUpdateState.Idle)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun check() {
        if (job?.isActive == true) return
        job =
            scope.launch {
                state.value = ForkUpdateState.Checking
                state.value =
                    try {
                        update()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Logger.w("DesktopUpdater", "No update: ${e.message}")
                        ForkUpdateState.Failed
                    }
            }
    }

    private fun update(): ForkUpdateState {
        val release = updater.newer() ?: return ForkUpdateState.Newest
        if (!updater.isWaiting(release)) {
            updater.fetch(release) { state.value = ForkUpdateState.Downloading(release.version, it) }
        }
        return ForkUpdateState.Ready(release.version)
    }
}

/** Empty when this is not the portable app, or the build has no update address. */
val updaterModule =
    module {
        val folder = PortableFolder.current
        if (folder != null && BuildKonfig.forkUpdateAddress.isNotBlank()) {
            single<ForkUpdater> { DesktopUpdater(PortableUpdater(folder, BuildKonfig.forkUpdateAddress, BuildKonfig.versionCode)) }
        }
    }

/** Runs once the window is there: a new version that stays up this long has started. */
suspend fun afterPortableStart(
    updater: ForkUpdater?,
    dataStoreManager: DataStoreManager,
) {
    val folder = PortableFolder.current ?: return
    delay(STARTED_AFTER_MS)
    folder.confirmStarted()
    if (updater != null && dataStoreManager.forkSwitch(ForkPrefs.AUTO_UPDATE).first()) updater.check()
}

private const val STARTED_AFTER_MS = 5_000L
