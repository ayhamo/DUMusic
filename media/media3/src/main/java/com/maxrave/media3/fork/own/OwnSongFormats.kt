/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork.own

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import com.maxrave.common.fork.isOwnSong
import org.simpmusic.fork.ownmusic.OwnStreams
import org.simpmusic.fork.sources.SourceException

/** The user's own files come in every format; YouTube's need only the few [youTube] knows. */
@UnstableApi
internal class OwnSongExtractors(
    private val youTube: ExtractorsFactory,
    private val streams: Lazy<OwnStreams>,
) : ExtractorsFactory {
    private val all = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true).setConstantBitrateSeekingAlwaysEnabled(true)

    override fun createExtractors(): Array<Extractor> = youTube.createExtractors()

    override fun createExtractors(
        uri: Uri,
        responseHeaders: Map<String, List<String>>,
    ): Array<Extractor> {
        val id = uri.toString()
        if (!isOwnSong(id)) return youTube.createExtractors(uri, responseHeaders)
        val extractors = all.createExtractors(uri, responseHeaders)
        val durationMs = streams.value.durationMs(id) ?: return extractors
        return Array(extractors.size) { KnownDuration(extractors[it], durationMs * 1000) }
    }
}

/** Sound this device has no decoder for. ExoPlayer says nothing then: it plays the song silently. */
internal fun soundCannotBeDecoded(
    songId: String?,
    tracks: Tracks,
): Boolean = isOwnSong(songId) && tracks.containsType(C.TRACK_TYPE_AUDIO) && !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO)

internal fun undecodable() = PlaybackException("No decoder for this file", null, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)

/** A source that said no: it has been asked often enough already, see `LocationOpener`. */
internal fun Throwable.isOwnSourceError(): Boolean = generateSequence(this) { it.cause }.take(5).any { it is SourceException }
