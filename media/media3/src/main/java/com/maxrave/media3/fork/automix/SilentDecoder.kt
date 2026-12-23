/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
 */
package com.maxrave.media3.fork.automix

import android.content.Context
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.source.MediaSource
import fork.automix.mix.IncomingSong
import java.nio.ByteBuffer

/** Where a [SilentDecoder] puts a song's samples; called on its playback thread. */
internal interface DecodedInto {
    /** Nothing more is wanted. */
    val full: Boolean

    /** Before the first samples: their song second and rate. */
    fun begin(songSecond: Double, rate: Int)

    fun push(stereo: FloatArray, frames: Int)

    /** The song has ended. */
    fun finish()
}

/** The next song's part of a mix, in memory. */
internal class IntoMix(private val song: IncomingSong) : DecodedInto {
    override val full get() = song.complete

    override fun begin(songSecond: Double, rate: Int) = song.begin(songSecond, rate)

    override fun push(stereo: FloatArray, frames: Int) {
        song.push(stereo, frames)
    }

    override fun finish() = song.finish()
}

/**
 * Decodes a song as fast as it comes, with no sound. It is a player whose output is taken away, so the song comes
 * through the same source, cache, decoder and timestamps as when it plays. Main thread, like any player; the decoding
 * itself runs on [looper] if one is given.
 */
@OptIn(UnstableApi::class)
internal class SilentDecoder(
    context: Context,
    sources: MediaSource.Factory,
    item: MediaItem,
    private val song: DecodedInto,
    fromSec: Double,
    looper: Looper? = null,
) {
    @Volatile
    var failed: String? = null
        private set

    private val player =
        ExoPlayer
            .Builder(
                context,
                object : DefaultRenderersFactory(context) {
                    override fun buildAudioSink(
                        context: Context,
                        enableFloatOutput: Boolean,
                        enableAudioTrackPlaybackParams: Boolean,
                    ): AudioSink = CaptureSink(DefaultAudioSink.Builder(context).build())
                },
            ).setMediaSourceFactory(sources)
            .apply { looper?.let(::setPlaybackLooper) }
            .build()

    init {
        player.trackSelectionParameters =
            player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        player.addListener(
            object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    failed = error.errorCodeName
                }

                // ExoPlayer says nothing then and plays on without sound
                override fun onTracksChanged(tracks: Tracks) {
                    if (!tracks.isEmpty && !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO, true)) failed = "no sound this device can decode"
                }
            },
        )
        player.setMediaItem(item, (fromSec * 1000).toLong())
        player.prepare()
        player.play()
    }

    /** The song's length, null before it is known. */
    val durationSec: Double? get() = player.duration.takeIf { it != C.TIME_UNSET }?.let { it / 1000.0 }

    fun release() = player.release()

    /** Takes what the renderer would play, as fast as it comes; the output underneath is never opened. */
    private inner class CaptureSink(delegate: AudioSink) : ForwardingAudioSink(delegate) {
        private val clock = SongClock()
        private var rate = 0
        private var channels = 0
        private var float = false
        private var begun = false
        private var ended = false
        private var stereo = FloatArray(0)
        private var writtenUs = AudioSink.CURRENT_POSITION_NOT_SET

        override fun configure(audioSinkConfig: AudioSinkConfig) {
            val format = audioSinkConfig.format
            clock.configured(format)
            if (begun && format.sampleRate != rate) failed = "the rate changes inside the song"
            rate = format.sampleRate
            channels = format.channelCount
            float = format.pcmEncoding == C.ENCODING_PCM_FLOAT
            if (channels !in 1..2) failed = "$channels channels"
            if (!float && format.pcmEncoding != C.ENCODING_PCM_16BIT) failed = "encoding ${format.pcmEncoding}"
        }

        override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
            clock.offsetUs = outputStreamOffsetUs
        }

        override fun handleBuffer(
            buffer: ByteBuffer,
            presentationTimeUs: Long,
            encodedAccessUnitCount: Int,
        ): Boolean {
            if (failed != null || song.full) return false
            if (!begun) {
                begun = true
                song.begin(clock.raw(presentationTimeUs) / 1e6, rate)
            }
            val n = buffer.remaining() / (channels * if (float) 4 else 2)
            if (stereo.size < n * 2) stereo = FloatArray(n * 2)
            for (f in 0 until n) {
                val l = if (float) buffer.getFloat() else buffer.getShort() / 32768f
                stereo[2 * f] = l
                stereo[2 * f + 1] = if (channels == 1) l else if (float) buffer.getFloat() else buffer.getShort() / 32768f
            }
            song.push(stereo, n)
            writtenUs = presentationTimeUs + n * C.MICROS_PER_SECOND / rate
            return true
        }

        override fun playToEndOfStream() {
            if (!ended && failed == null) song.finish()
            ended = true
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean) = writtenUs

        override fun hasPendingData() = begun && !ended

        override fun isEnded() = ended

        override fun flush() = Unit

        override fun play() = Unit

        override fun pause() = Unit

        override fun handleDiscontinuity() = Unit
    }
}
