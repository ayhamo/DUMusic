package com.maxrave.media3.fork.automix

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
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

/**
 * Decodes the next song's part of a mix ahead of time, into memory. It is a second player with no sound output, so the
 * song comes through the same source, cache, decoder and timestamps as when it plays. Main thread, like any player.
 */
@OptIn(UnstableApi::class)
internal class IncomingDecoder(
    context: Context,
    sources: MediaSource.Factory,
    item: MediaItem,
    private val song: IncomingSong,
    fromSec: Double,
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
            },
        )
        player.setMediaItem(item, (fromSec * 1000).toLong())
        player.prepare()
        player.play()
    }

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
            if (failed != null || song.complete) return false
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
