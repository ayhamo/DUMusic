/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork.addons

import android.content.Context
import androidx.media3.common.C
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import java.util.WeakHashMap
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import com.maxrave.domain.fork.addons.MarkedExplicit
import com.maxrave.domain.repository.StreamRepository
import com.maxrave.media3.extension.isFullyCached
import com.maxrave.media3.fork.automix.AutomixVoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import org.simpmusic.fork.addonplay.AddonSystem

/** Chooses between a copy and YouTube's audio whenever the app builds a song's source. */
@OptIn(UnstableApi::class)
internal class PhoneCopies(val system: AddonSystem, private val downloads: Cache, private val streams: StreamRepository, private val marked: MarkedExplicit) {
    val sources = CopySources(system.http, system::renew)

    /** SimpMusic's own way from an item to its source, set by whoever has it. */
    lateinit var usual: (MediaItem) -> MediaSource

    private val voices = WeakHashMap<ExoPlayer, AutomixVoice>()

    /** For whoever must hear YouTube's sound, such as a mix, whose analysis is of it. */
    val youtubeOnly: MediaSource.Factory =
        object : MediaSource.Factory {
            override fun createMediaSource(mediaItem: MediaItem) = youtube(mediaItem)

            override fun getSupportedTypes() = intArrayOf(C.CONTENT_TYPE_OTHER)

            override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider) = this

            override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy) = this
        }

    /** Every player the app makes. */
    fun register(
        player: ExoPlayer,
        voice: AutomixVoice,
        gain: AddonGain,
    ) {
        voices[player] = voice
        player.addListener(gain)
    }

    fun voiceOf(player: ExoPlayer): AutomixVoice? = voices[player]

    /** The copy that is ready for [item], or null when the usual source is right. */
    fun sourceFor(item: MediaItem): MediaSource? {
        if (item.localConfiguration?.tag === YOUTUBE) return null
        val ready = system.readyFor(item.mediaId) ?: return null
        return if (downloads.isFullyCached(item.mediaId, 0L)) null else sources.playing(item, ready)
    }

    fun youtube(item: MediaItem): MediaSource = usual(item.buildUpon().setTag(YOUTUBE).build())

    fun youtube(videoId: String): MediaSource =
        youtube(MediaItem.Builder().setMediaId(videoId).setUri(videoId).setCustomCacheKey(videoId).build())

    suspend fun isDownloaded(videoId: String): Boolean = withContext(Dispatchers.IO) { downloads.isFullyCached(videoId, 0L) }

    suspend fun isExplicit(videoId: String): Boolean? = withContext(Dispatchers.IO) { marked.of(videoId) }

    suspend fun youtubeKbps(videoId: String): Int? =
        withContext(Dispatchers.IO) { streams.getNewFormat(videoId).firstOrNull()?.bitrate?.let { it / 1000 }?.takeIf { it > 0 } }

    fun reader(context: Context) = SilentReader(context, sources, ::youtube)

    private companion object {
        /** Marks an item that has to come from YouTube. */
        val YOUTUBE = Any()
    }
}
