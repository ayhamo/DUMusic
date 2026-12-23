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
import org.simpmusic.fork.sources.SourceException

/** The user's own files come in every format; YouTube's need only the few [youTube] knows. */
@UnstableApi
internal class OwnSongExtractors(
    private val youTube: ExtractorsFactory,
) : ExtractorsFactory {
    private val all = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)

    override fun createExtractors(): Array<Extractor> = youTube.createExtractors()

    override fun createExtractors(
        uri: Uri,
        responseHeaders: Map<String, List<String>>,
    ): Array<Extractor> =
        if (isOwnSong(uri.toString())) all.createExtractors(uri, responseHeaders) else youTube.createExtractors(uri, responseHeaders)
}

/** Sound this device has no decoder for. ExoPlayer says nothing then: it plays the song silently. */
internal fun soundCannotBeDecoded(
    songId: String?,
    tracks: Tracks,
): Boolean = isOwnSong(songId) && tracks.containsType(C.TRACK_TYPE_AUDIO) && !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO)

internal fun undecodable() = PlaybackException("No decoder for this file", null, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)

/** A source that said no: it has been asked often enough already, see `LocationOpener`. */
internal fun Throwable.isOwnSourceError(): Boolean = generateSequence(this) { it.cause }.take(5).any { it is SourceException }
