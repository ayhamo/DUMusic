/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.entities.LyricsEntity
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.lyrics.LyricsSource
import com.maxrave.domain.data.model.metadata.Lyrics
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.LyricsCanvasRepository
import com.maxrave.domain.utils.Resource
import com.maxrave.domain.utils.toLyricsEntity
import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Saves the lyrics of a song that was just downloaded: the player saves them only while it plays, so a song first
 * played offline had none. One song at a time with a pause between, for the sake of the lyrics services.
 */
internal class DownloadLyrics(
    private val saved: suspend (videoId: String) -> LyricsEntity?,
    private val find: suspend (SongEntity) -> Lyrics?,
    private val save: suspend (LyricsEntity) -> Unit,
    scope: CoroutineScope,
    private val pause: Duration = 1.seconds,
) {
    private val songs = Channel<SongEntity>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (song in songs) {
                try {
                    if (fetch(song)) delay(pause)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.w(TAG, "No lyrics for the download ${song.videoId}: ${e.message}")
                }
            }
        }
    }

    fun add(song: SongEntity) {
        songs.trySend(song)
    }

    /** False when the song has lyrics already and no service was asked. */
    private suspend fun fetch(song: SongEntity): Boolean {
        if (hasLyrics(song.videoId)) return false
        val lyrics = find(song) ?: return true
        // Played meanwhile: what the player saved stays.
        if (!hasLyrics(song.videoId)) save(lyrics.toLyricsEntity(song.videoId))
        return true
    }

    private suspend fun hasLyrics(videoId: String) = saved(videoId)?.lines?.isNotEmpty() == true

    private companion object {
        const val TAG = "DownloadLyrics"
    }
}

/** The first of [sources] that has lyrics, as the player chooses: with [preferWords], the best timed ones of all. */
internal suspend fun bestLyrics(
    sources: List<LyricsSource>,
    preferWords: Boolean,
    ask: suspend (LyricsSource) -> Lyrics?,
): Lyrics? {
    var best: Lyrics? = null
    for (source in sources) {
        val found = ask(source)?.takeIf { !it.lines.isNullOrEmpty() } ?: continue
        if (found.syncRank() > (best?.syncRank() ?: -1)) best = found
        if (!preferWords || found.syncType == "RICH_SYNCED") break
    }
    return best
}

private fun Lyrics.syncRank() =
    when (syncType) {
        "RICH_SYNCED" -> 2
        "LINE_SYNCED" -> 1
        else -> 0
    }

/** Asks the services the user switched on, in their order; lyrics the user deleted count as none. */
internal class LyricsServices(
    private val repository: LyricsCanvasRepository,
    private val settings: DataStoreManager,
) {
    suspend fun find(song: SongEntity): Lyrics? {
        val artist =
            song.artistName
                ?.firstOrNull()
                ?.takeIf { !it.contains("Various Artists") }
                .orEmpty()
                .removeSuffix(" - Topic")
        val sources = settings.lyricsSources.first().filter { it.enabled }.map { it.source }
        return bestLyrics(sources, settings.preferWordSyncedLyrics.first()) { source ->
            withTimeoutOrNull(TIMEOUT) { ask(source, song, artist) }
                // The player files a deleted copy under the source's name.
                ?.takeIf { it.id?.let { id -> repository.isLyricsDeleted(song.videoId, source.name, id) } != true }
        }
    }

    private suspend fun ask(
        source: LyricsSource,
        song: SongEntity,
        artist: String,
    ): Lyrics? {
        val seconds = song.durationSeconds.takeIf { it > 0 }
        val answer =
            when (source) {
                LyricsSource.OWN -> {
                    return null
                }

                LyricsSource.YOUTUBE -> {
                    return repository
                        .getYouTubeCaption(settings.youtubeSubtitleLanguage.first(), song.videoId, settings.youtubeAutoCaptions.first())
                        .firstOrNull()
                        ?.data
                        ?.first
                }

                LyricsSource.SIMPMUSIC -> {
                    repository.getSimpMusicLyrics(song.videoId)
                }

                LyricsSource.SPOTIFY -> {
                    repository.getSpotifyLyrics(settings, "${song.title} $artist", seconds, song.title, song.artistName.orEmpty())
                }

                LyricsSource.LRCLIB -> {
                    repository.getLrclibLyricsData(artist, song.title, seconds)
                }

                LyricsSource.BETTER_LYRICS -> {
                    repository.getBetterLyrics(artist, song.title, seconds)
                }

                else -> {
                    repository.getLyricsFrom(source, song.title, artist, seconds, song.videoId)
                }
            }
        return answer.firstOrNull { it is Resource.Success }?.data
    }

    private companion object {
        val TIMEOUT = 12.seconds
    }
}
