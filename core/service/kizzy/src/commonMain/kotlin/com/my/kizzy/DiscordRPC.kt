package com.my.kizzy

import com.maxrave.common.fork.holdsOwnKey // fork
import com.maxrave.common.fork.isOwnSong // fork
import com.maxrave.domain.data.entities.SongEntity
import com.my.kizzy.rpc.KizzyRPC
import com.my.kizzy.rpc.RpcImage
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

class DiscordRPC(
    token: String,
) : KizzyRPC(token) {
    @OptIn(ExperimentalTime::class)
    suspend fun updateSong(
        currentPlaybackTimeMillis: Long,
        durationMillis: Long,
        playbackSpeed: Float = 1.0f,
        song: SongEntity,
    ) = runCatching {
        val currentTime = Clock.System.now().toEpochMilliseconds()

        val adjustedPlaybackTime = (currentPlaybackTimeMillis / playbackSpeed).toLong()
        val calculatedStartTime = currentTime - adjustedPlaybackTime

        val remainingDuration = durationMillis - currentPlaybackTimeMillis
        val adjustedRemainingDuration = (remainingDuration / playbackSpeed).toLong()

        setActivity(
            name = APP_NAME,
            details = song.title,
            state = song.artistName?.joinToString(", "),
            largeImage = song.thumbnails?.takeUnless(::holdsOwnKey)?.let { RpcImage.ExternalImage(it) }, // fork
            smallImage = null, // fork: it was SimpMusic's logo
            largeText = song.albumName,
            buttons =
                listOfNotNull(
                    ("Listen on YouTube Music" to "https://music.youtube.com/watch?v=${song.videoId}").takeUnless { isOwnSong(song.videoId) }, // fork
                ).ifEmpty { null }, // fork: an own song has no page to open
            type = Type.LISTENING,
            since = currentTime,
            startTime = calculatedStartTime,
            endTime = currentTime + adjustedRemainingDuration,
            applicationId = APPLICATION_ID,
        )
    }

    companion object {
        private const val APPLICATION_ID = "1271273225120125040"
        private const val APP_NAME: String = "MusicFork" // fork
    }
}