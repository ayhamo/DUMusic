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
package com.maxrave.media3.fork.addons

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.source.MediaSource
import com.maxrave.logger.Logger
import com.maxrave.media3.fork.automix.SongClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.simpmusic.fork.addonplay.play.Sound
import org.simpmusic.fork.addonplay.play.SoundReader
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.fit.Resample
import org.simpmusic.fork.addons.fit.WindowFit
import java.nio.ByteBuffer

/**
 * Decodes a few seconds of a source into memory as fast as they come, by a player without an output: the sound goes
 * through the very decoder and timestamps it will play with.
 */
@OptIn(UnstableApi::class)
internal class SilentReader(
    private val context: Context,
    private val copies: CopySources,
    private val youtube: (videoId: String) -> MediaSource,
) : SoundReader {
    override suspend fun youtube(
        videoId: String,
        fromSec: Double,
        seconds: Double,
    ): Sound? = read(fromSec, seconds) { youtube(videoId) }

    override suspend fun copy(
        copy: AddonCopy,
        fromSec: Double,
        seconds: Double,
    ): Sound? = read(fromSec, seconds) { copies.plain(copy) }

    private suspend fun read(
        fromSec: Double,
        seconds: Double,
        source: () -> MediaSource,
    ): Sound? =
        withContext(Dispatchers.Main) {
            val taken = Taken(fromSec, seconds)
            val player =
                ExoPlayer
                    .Builder(
                        context,
                        object : DefaultRenderersFactory(context) {
                            override fun buildAudioSink(
                                context: Context,
                                enableFloatOutput: Boolean,
                                enableAudioTrackPlaybackParams: Boolean,
                            ): AudioSink = CaptureSink(DefaultAudioSink.Builder(context).build(), taken)
                        },
                    ).build()
            try {
                val format = FormatSeen()
                player.addAnalyticsListener(format)
                player.addListener(
                    object : Player.Listener {
                        override fun onPlayerError(error: PlaybackException) = taken.fail(error.errorCodeName)

                        // A song without a sound this device can decode would otherwise play on in silence.
                        override fun onTracksChanged(tracks: Tracks) {
                            if (!tracks.isEmpty && !tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)) taken.fail("no decoder for it")
                        }
                    },
                )
                player.trackSelectionParameters =
                    player.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                player.setMediaSource(source(), (fromSec * 1000).toLong())
                player.prepare()
                player.play()
                val done = withTimeoutOrNull(TIMEOUT_MS) { taken.done.await() } ?: false
                if (!done) {
                    Logger.w("Addons", "couldn't read a part of a song: ${taken.failed ?: "too slow"}")
                    return@withContext null
                }
                val duration = player.duration.takeIf { it != C.TIME_UNSET }?.let { it / 1000.0 }
                val mono = withContext(Dispatchers.Default) { taken.forFit() }
                format.seen.let {
                    Sound(mono, codecOf(it?.sampleMimeType), duration, taken.rate, bitDepthOf(it?.pcmEncoding), it?.channelCount?.takeIf { n -> n > 0 })
                }
            } finally {
                player.release()
            }
        }

    private class FormatSeen : AnalyticsListener {
        var seen: Format? = null

        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            seen = format
        }
    }

    private companion object {
        const val TIMEOUT_MS = 25_000L
    }
}

/** The samples of `[fromSec, fromSec + seconds)`, filled by the player's audio thread. */
private class Taken(private val fromSec: Double, private val seconds: Double) {
    val done = CompletableDeferred<Boolean>()

    @Volatile
    var failed: String? = null
        private set

    @Volatile
    var rate = 0
        private set
    private var startSec = 0.0
    private var mono = FloatArray(0)
    private var count = 0

    fun fail(why: String) {
        failed = why
        done.complete(false)
    }

    fun begin(
        atSec: Double,
        rate: Int,
    ) {
        startSec = atSec
        this.rate = rate
        mono = FloatArray(((fromSec + seconds - atSec).coerceAtLeast(0.0) * rate).toInt() + 1)
    }

    fun add(sample: Float) {
        if (count < mono.size) mono[count++] = sample
        if (count == mono.size) done.complete(true)
    }

    /** The song may end inside the part. */
    fun end() = done.complete(count > 0)

    fun forFit(): FloatArray =
        Resample.to(
            mono.copyOf(count),
            rate.toDouble(),
            WindowFit.RATE.toDouble(),
            WindowFit.RATE / 2.0,
            (fromSec - startSec) * WindowFit.RATE,
            (seconds * WindowFit.RATE).toInt(),
        )
}

@OptIn(UnstableApi::class)
private class CaptureSink(delegate: AudioSink, private val taken: Taken) : ForwardingAudioSink(delegate) {
    private val clock = SongClock()
    private var rate = 0
    private var channels = 1
    private var encoding = C.ENCODING_PCM_16BIT
    private var begun = false
    private var ended = false
    private var writtenUs = AudioSink.CURRENT_POSITION_NOT_SET

    override fun configure(audioSinkConfig: AudioSinkConfig) {
        val format = audioSinkConfig.format
        clock.configured(format)
        if (begun && format.sampleRate != rate) taken.fail("the rate changes inside the song")
        rate = format.sampleRate
        channels = format.channelCount
        encoding = format.pcmEncoding
        if (bytesOf(encoding) == 0) taken.fail("undecoded sound")
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        clock.offsetUs = outputStreamOffsetUs
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        val width = bytesOf(encoding)
        if (width == 0 || taken.done.isCompleted) return false
        if (!begun) {
            begun = true
            taken.begin(clock.raw(presentationTimeUs) / 1e6, rate)
        }
        val frames = buffer.remaining() / (width * channels)
        repeat(frames) {
            var sum = 0f
            repeat(channels) { sum += sample(buffer) }
            taken.add(sum / channels)
        }
        writtenUs = presentationTimeUs + frames * C.MICROS_PER_SECOND / rate
        return true
    }

    /** Media3 hands PCM over in the device's order, which is little-endian. */
    private fun sample(buffer: ByteBuffer): Float =
        when (encoding) {
            C.ENCODING_PCM_16BIT -> buffer.getShort() / 32768f
            C.ENCODING_PCM_FLOAT -> buffer.getFloat()
            C.ENCODING_PCM_32BIT -> buffer.getInt() / 2147483648f
            else -> ((buffer.get().toInt() and 0xFF) or ((buffer.get().toInt() and 0xFF) shl 8) or (buffer.get().toInt() shl 16)) / 8388608f
        }

    override fun playToEndOfStream() {
        if (!ended) taken.end()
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

private fun bytesOf(encoding: Int) =
    when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

private fun bitDepthOf(encoding: Int?): Int? =
    when (encoding) {
        C.ENCODING_PCM_16BIT -> 16
        C.ENCODING_PCM_24BIT -> 24
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
        else -> null
    }

private fun codecOf(mime: String?): String? =
    when (mime) {
        null -> null
        "audio/mpeg" -> "mp3"
        "audio/mp4a-latm" -> "aac"
        "audio/raw" -> "wav"
        else -> mime.removePrefix("audio/")
    }
