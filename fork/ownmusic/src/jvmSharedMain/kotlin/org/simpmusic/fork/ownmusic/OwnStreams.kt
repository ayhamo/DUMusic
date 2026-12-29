/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.domain.fork.OwnSongFailureMemory
import com.maxrave.domain.fork.OwnSongFailures
import org.simpmusic.fork.ownmusic.radio.OwnRadio
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.media.LocationOpener
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.OpenedBytes
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Where the players get the user's own songs from, by the id they have in the queue. What goes wrong is
 * kept in [failures] for the message the user sees.
 */
class OwnStreams(
    private val opener: LocationOpener,
    private val failures: OwnSongFailureMemory = OwnSongFailures,
    private val nowMs: () -> Long = System::currentTimeMillis,
    /** The song's file, when a whole one is on this device. */
    private val onDevice: (SourceKey) -> File? = { null },
    private val qualityOf: suspend (MusicSource) -> StreamQuality = { StreamQuality.Original },
    private val radio: OwnRadio? = null,
    /** "Downloaded music only" is on. */
    private val offline: () -> Boolean = { false },
    /** A player asks for the song to play it now. */
    private val onPlay: (SourceKey) -> Unit = {},
    /** For songs the server converts: those can't be opened again in the middle when a long pause ends the connection. */
    private val converted: LocationOpener = opener,
    private val sourceOf: suspend (SourceKey) -> MusicSource?,
) {
    /** Changes when the song is asked for again, even if its address is asked for anew. */
    private class Found(val location: MediaLocation, val quality: StreamQuality, val durationMs: Long?, val at: Long, @Volatile var usedAt: Long = at)

    private class Failed(val reason: SourceException, val at: Long)

    // A player opens a song many times over: seeks, the waveform, the next song ahead of time.
    private val found = ConcurrentHashMap<String, Found>()
    private val failed = ConcurrentHashMap<String, Failed>()

    /**
     * Where song [id] is. A failure of a moment ago is given again instead of waiting for the server twice. Without
     * [playsNow] it is only read, and nothing that is being loaded ahead makes room for it.
     */
    suspend fun locate(id: String, playsNow: Boolean = true): MediaLocation {
        val song = id.removePrefix(MERGING_DATA_TYPE.VIDEO)
        SourceKey.parse(song)?.takeIf { it.kind == ItemKind.Radio }?.let { return station(it) }
        val playing = found[song]?.takeIf { nowMs() - it.usedAt < PLAYING_MS }
        playing?.usedAt = nowMs()
        // A player that has begun with converted bytes can't go on in the middle of the original.
        if (playing?.quality !is StreamQuality.Converted) {
            SourceKey.parse(song)?.let { key ->
                if (playsNow) onPlay(key)
                onDevice(key)?.let { return MediaLocation.Local(it.toURI().toString(), "$song:${it.name}") }
            }
        }
        failed[song]?.let { if (nowMs() - it.at < FAILURE_MS) throw it.reason else failed.remove(song) }
        playing?.let { if (nowMs() - it.at < LOCATION_MS) return it.location }
        return try {
            val key = SourceKey.parse(song) ?: throw SourceException(Problem.NotFound, "That isn't one of your songs")
            val source = sourceOf(key)
                ?: throw SourceException(Problem.Login, "The place this song is from was removed, or needs you to sign in again")
            val quality = playing?.quality ?: qualityOf(source)
            val location = source.stream(key, quality)
            if (offline() && location !is MediaLocation.Local) throw SourceException(Problem.Unreachable, "That song isn't on this device")
            val duration = if (quality is StreamQuality.Converted) playing?.durationMs ?: source.song(key).durationMs else null
            remember(song, Found(location, quality, duration, nowMs()))
            location
        } catch (e: SourceException) {
            throw failure(song, e)
        }
    }

    /** The song's bytes from [position] on. Blocks while it connects. */
    suspend fun open(id: String, position: Long = 0): OpenedBytes = open(id, locate(id), position)

    fun open(id: String, location: MediaLocation, position: Long): OpenedBytes {
        val song = id.removePrefix(MERGING_DATA_TYPE.VIDEO)
        return try {
            openAnything(song, location, position).also { failures.answered(song) }
        } catch (e: SourceException) {
            throw failure(song, e)
        }
    }

    private fun openAnything(song: String, location: MediaLocation, position: Long): OpenedBytes {
        val station = SourceKey.parse(song)?.takeIf { it.kind == ItemKind.Radio }
        if (station != null) return checkNotNull(radio).open(station)
        val from = if (found[song]?.quality is StreamQuality.Converted) converted else opener
        return from.open(location, position, onGiveUp = { failure(song, it) })
    }

    private suspend fun station(key: SourceKey): MediaLocation = try {
        val found = radio?.find(key) ?: throw SourceException(Problem.NotSupported, "Radio can't be played here")
        MediaLocation.Http(found.streamUrl, emptyMap(), key.toString())
    } catch (e: SourceException) {
        throw failure(key.toString(), e)
    }

    /** Forgets what was found out, for when a source is added, changed or removed. */
    fun forget() {
        found.clear()
        failed.clear()
    }

    /** How long a song is that the server converts: its bytes don't say so before the last one. */
    fun durationMs(id: String): Long? = found[id.removePrefix(MERGING_DATA_TYPE.VIDEO)]?.durationMs

    private fun remember(song: String, new: Found) {
        if (found.size >= MAX_SONGS) found.clear()
        found[song] = new
    }

    private fun failure(song: String, reason: SourceException): SourceException {
        found.remove(song)
        if (failed.size >= MAX_SONGS) failed.clear()
        failed[song] = Failed(reason, nowMs())
        failures.noAnswer(song, reason.message.orEmpty())
        return reason
    }

    private companion object {
        const val LOCATION_MS = 5 * 60_000L

        /** A player may still be in the middle of a song it hasn't asked bytes of for this long. */
        const val PLAYING_MS = 30 * 60_000L
        const val FAILURE_MS = 3_000L
        const val MAX_SONGS = 200
    }
}
