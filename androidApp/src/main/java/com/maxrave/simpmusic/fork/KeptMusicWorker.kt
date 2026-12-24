/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.maxrave.simpmusic.R
import com.maxrave.simpmusic.fork.own.keptNotificationText
import com.maxrave.simpmusic.fork.own.keptTitle
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.simpmusic.fork.ownmusic.kept.KeptMusic
import org.simpmusic.fork.ownmusic.kept.KeptState

/** Keeps the app alive while kept music is compared and fetched, with a notification while songs are missing. */
class KeptMusicWorker(
    private val context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params),
    KoinComponent {
    private val kept: KeptMusic by inject()

    override suspend fun doWork(): Result {
        kept.start()
        // In an app that is already running start() does nothing, and awaitIdle() alone would return at once.
        kept.sync()
        coroutineScope {
            val showing = launch { kept.state.collect { if (it.working && !it.whole) show(it) } }
            kept.awaitIdle()
            showing.cancel()
        }
        return if (kept.state.value.whole || runAttemptCount >= MAX_TRIES) Result.success() else Result.retry()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = info(kept.state.value)

    private suspend fun show(state: KeptState) {
        try {
            setForeground(info(state))
        } catch (_: IllegalStateException) {
            // Android doesn't let every worker started in the background do this; it then has ten minutes at a time.
        }
    }

    private suspend fun info(state: KeptState): ForegroundInfo {
        val notification = notification(state)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(ID, notification)
        }
    }

    private suspend fun notification(state: KeptState): Notification {
        val title = keptTitle()
        context
            .getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, title, NotificationManager.IMPORTANCE_LOW))
        return NotificationCompat
            .Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.mono)
            .setContentTitle(title)
            .setContentText(state.keptNotificationText())
            .setProgress(state.wanted, state.have, state.wanted == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private companion object {
        const val CHANNEL = "kept_music"
        const val ID = 7301
        const val MAX_TRIES = 5
    }
}
