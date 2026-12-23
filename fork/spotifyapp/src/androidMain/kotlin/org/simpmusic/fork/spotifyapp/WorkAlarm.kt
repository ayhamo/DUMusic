/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import org.koin.mp.KoinPlatform
import org.simpmusic.fork.spotify.SpotifyJob
import org.simpmusic.fork.spotifyapp.jobs.Alarm
import org.simpmusic.fork.spotifyapp.jobs.Jobs
import java.util.concurrent.TimeUnit

class WorkAlarm(private val context: Context) : Alarm {
    override fun set(job: SpotifyJob, timeMs: Long) {
        val network = when (job) {
            SpotifyJob.Sync -> NetworkType.UNMETERED
            SpotifyJob.PlaceHistory -> NetworkType.CONNECTED
        }
        val request = OneTimeWorkRequestBuilder<SpotifyWorker>()
            .setInputData(workDataOf(SpotifyWorker.JOB to job.name))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .setInitialDelay((timeMs - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(name(job), ExistingWorkPolicy.REPLACE, request)
    }

    override fun clear(job: SpotifyJob) {
        WorkManager.getInstance(context).cancelUniqueWork(name(job))
    }

    private fun name(job: SpotifyJob) = "fork_spotify_${job.name}"
}

class SpotifyWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val job = SpotifyJob.entries.find { it.name == inputData.getString(JOB) } ?: return Result.failure()
        KoinPlatform.getKoin().get<Jobs>().run(job)
        return Result.success()
    }

    internal companion object {
        const val JOB = "job"
    }
}
