/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork.own

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.searchResult.songs.SongsResult
import com.maxrave.domain.fork.ForkPrefs
import com.maxrave.domain.fork.forkSwitch
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.SearchRepository
import com.maxrave.domain.utils.Resource
import com.maxrave.kotlinytmusicscraper.YouTube
import com.maxrave.logger.Logger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * Counts plays of the user's own songs in their YouTube history, when they turned that on. YouTube only
 * ever hears a title with its artists, as someone would type them, and then the id of its own song. A
 * play that can't be sent at once is dropped: YouTube would put it at the wrong time.
 */
internal class OwnHistory(
    private val isOn: suspend () -> Boolean,
    /** Null when the search failed, which is no answer. */
    private val search: suspend (String) -> List<SongsResult>?,
    private val report: suspend (videoId: String) -> Unit,
    private val matches: DataStore<Preferences>,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val one = Mutex()

    suspend fun heard(song: SongEntity) {
        if (!isOn()) return
        one.withLock { match(song) }?.let { report(it) }
    }

    /** What was found is kept, "nothing" for a week: YouTube may get the song later. */
    private suspend fun match(song: SongEntity): String? {
        val name = stringPreferencesKey(song.videoId)
        matches.data.first()[name]?.let { kept ->
            val (id, at) = kept.split('|').takeIf { it.size == 2 } ?: listOf(NONE, "0")
            if (id != NONE) return id
            if (now() - (at.toLongOrNull() ?: 0) < NONE_FOR) return null
        }
        val artists = song.artistName.orEmpty().filter { it.isNotBlank() }
        if (song.title.isBlank() || artists.isEmpty()) return null
        val found = search("${song.title} ${artists.joinToString(" ")}") ?: return null
        val id = sureMatch(song, found)?.videoId
        matches.edit { it[name] = "${id ?: NONE}|${now()}" }
        return id
    }

    private companion object {
        const val NONE = "-"
        val NONE_FOR = 7.days.inWholeMilliseconds
    }
}

internal fun ownHistory(
    settings: DataStoreManager,
    songs: SearchRepository,
    youTube: YouTube,
    matches: DataStore<Preferences>,
) = OwnHistory(
    isOn = { settings.forkSwitch(ForkPrefs.OWN_IN_YOUTUBE_HISTORY).first() && settings.loggedIn.first() == DataStoreManager.TRUE },
    search = { words -> (songs.getSearchDataSong(words).firstOrNull() as? Resource.Success)?.data },
    report = { id -> youTube.reportPlay(id) },
    matches = matches,
)

/** The same reports as for a song played from YouTube. */
private suspend fun YouTube.reportPlay(videoId: String) {
    val (play, tracking) = playbackTracking(videoId).getOrNull() ?: return
    fun String?.onMusic() = this?.replace("https://s.youtube.com", "https://music.youtube.com")
    val started = tracking?.videostatsPlaybackUrl?.baseUrl.onMusic() ?: return
    val active = tracking?.atrUrl?.baseUrl.onMusic() ?: return
    val watched = tracking?.videostatsWatchtimeUrl?.baseUrl.onMusic() ?: return
    initPlayback(started, active, watched, play, null).onFailure { Logger.w("OwnHistory", "YouTube didn't take a play: ${it::class.simpleName}") }
}
