/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.maxrave.domain.fork.OwnPrefs
import com.maxrave.domain.fork.forkSwitch
import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import org.simpmusic.fork.ownmusic.kept.KeptMusic
import java.util.concurrent.TimeUnit

/** Has Android wake the app for kept music: every few hours, and until everything asked for is here. */
class KeptMusicScheduler(
    private val context: Context,
    private val kept: KeptMusic,
    private val settings: DataStoreManager,
) {
    private data class Need(
        val anything: Boolean,
        val missing: Boolean,
        val onMobile: Boolean,
    )

    /** The network rule the waiting [NOW] work was given. */
    private var askedOnMobile: Boolean? = null

    /** Call from a scope that lives as long as the application. */
    suspend fun observeAndSchedule() {
        combine(kept.state, settings.forkSwitch(OwnPrefs.KEEP_ON_MOBILE)) { state, onMobile ->
            Need(state.lists.isNotEmpty(), !state.whole, onMobile)
        }.distinctUntilChanged().collect(::schedule)
    }

    private fun schedule(need: Need) {
        val work = WorkManager.getInstance(context)
        if (!need.anything) {
            work.cancelUniqueWork(REGULAR)
            work.cancelUniqueWork(NOW)
            return
        }
        val network = if (need.onMobile) NetworkType.CONNECTED else NetworkType.UNMETERED
        val constraints = Constraints.Builder().setRequiredNetworkType(network).build()
        val regular = PeriodicWorkRequestBuilder<KeptMusicWorker>(6, TimeUnit.HOURS).setConstraints(constraints).build()
        work.enqueueUniquePeriodicWork(REGULAR, ExistingPeriodicWorkPolicy.UPDATE, regular)
        if (need.missing) {
            val now = OneTimeWorkRequestBuilder<KeptMusicWorker>().setConstraints(constraints).build()
            // Work that waits keeps the network rule it was made with, so a changed rule needs new work.
            val changed = askedOnMobile != null && askedOnMobile != need.onMobile
            work.enqueueUniqueWork(NOW, if (changed) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, now)
            askedOnMobile = need.onMobile
        }
    }

    private companion object {
        const val REGULAR = "KeptMusic"
        const val NOW = "KeptMusicNow"
    }
}
