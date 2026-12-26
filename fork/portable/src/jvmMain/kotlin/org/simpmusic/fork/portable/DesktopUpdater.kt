/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.portable

import com.maxrave.domain.fork.ForkPrefs
import com.maxrave.domain.fork.ForkUpdateState
import com.maxrave.domain.fork.ForkUpdater
import com.maxrave.domain.fork.forkSwitch
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.logger.Logger
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class DesktopUpdater(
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

/** Null when this is not the portable app, or the build has no update [address]. */
fun desktopUpdater(
    address: String,
    build: Int,
): ForkUpdater? = PortableFolder.current?.takeIf { address.isNotBlank() }?.let { DesktopUpdater(PortableUpdater(it, address, build)) }

/** Runs once the window is there: a new version that stays up this long has started. */
suspend fun afterPortableStart(
    updater: ForkUpdater?,
    dataStoreManager: DataStoreManager,
) {
    val folder = PortableFolder.current ?: return
    delay(STARTED_AFTER_MS)
    folder.confirmStarted()
    if (updater != null && dataStoreManager.forkSwitch(ForkPrefs.AUTO_UPDATE).first()) updater.check()
    // The launcher that watches a new version removes the old one first. Without one, the next start does.
    repeat(LAUNCHER_LOOKS) { if (folder.isOnTrial) delay(LAUNCHER_LOOK_MS) }
    withContext(Dispatchers.IO) {
        try {
            folder.exchangeLauncher()
        } catch (e: IOException) {
            Logger.w("DesktopUpdater", "The launcher stays the old one: ${e.message}")
        }
    }
}

private const val STARTED_AFTER_MS = 5_000L
private const val LAUNCHER_LOOKS = 60
private const val LAUNCHER_LOOK_MS = 500L
