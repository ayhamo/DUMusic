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
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.extension.isVideo
import com.maxrave.logger.Logger
import com.maxrave.media3.exoplayer.toMedia3MediaItem
import com.maxrave.media3.fork.automix.AutomixVoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.simpmusic.fork.addonplay.AddonSystem
import org.simpmusic.fork.addonplay.play.AddonPlayer
import org.simpmusic.fork.addonplay.play.Now
import org.simpmusic.fork.addonplay.play.ReadyCopy
import org.simpmusic.fork.addonplay.play.Swap
import org.simpmusic.fork.addonplay.play.Track
import org.simpmusic.fork.addons.Song
import kotlin.math.abs

/** The phone's player as the addons use it. */
@OptIn(UnstableApi::class)
internal class PhoneAddonPlayer(private val deck: PhoneDeck, private val media: PhoneCopies) : AddonPlayer {
    private val system: AddonSystem = media.system

    fun start(context: Context) = system.attach(this, media.reader(context))

    override suspend fun now(): Now? =
        onMain {
            val item = deck.item ?: return@onMain null
            val player = deck.steady ?: return@onMain null
            Now(
                track = trackOf(item, player.duration),
                source = player.currentMediaItem?.addonCopy(),
                playing = deck.wantsToPlay,
                stalled = player.playbackState == Player.STATE_BUFFERING || player.playerError != null,
                positionSec = player.currentPosition / 1000.0,
                durationSec = player.duration.coerceAtLeast(0) / 1000.0,
                nextInSec = deck.msUntilNext() / 1000.0,
            )
        }

    override suspend fun next(): Track? = onMain { deck.nextItem?.let { trackOf(it, deck.knownDurationMs(it.mediaId) ?: C.TIME_UNSET) } }

    override suspend fun reloadNext(videoId: String) = onMain { deck.prepareAgain(videoId) }

    override suspend fun reload() = onMain { deck.reload() }

    /** True when a copy stopped working: YouTube's audio goes on from the same second. */
    fun tookOver(
        player: ExoPlayer,
        error: PlaybackException,
    ): Boolean = gaveUp(player, error).also { if (it) deck.reload() }

    /** The same for a song that is only being prepared. */
    fun nextTookOver(
        player: ExoPlayer,
        videoId: String,
        error: PlaybackException,
    ): Boolean = gaveUp(player, error).also { if (it) deck.prepareAgain(videoId) }

    private fun gaveUp(
        player: ExoPlayer,
        error: PlaybackException,
    ): Boolean {
        val copy = player.currentMediaItem?.addonCopy() ?: return false
        Logger.w(TAG, "the copy of ${copy.song.id} stopped: ${error.errorCodeName}; back to YouTube")
        system.failed(copy, notDecoded = error.errorCode in DECODING)
        return true
    }

    /** A copy is taking over, or YouTube's audio from it: no mix may be planned meanwhile. */
    var swapping = false
        private set

    /**
     * A second, silent player starts the song from [to] at the same moment, is moved into step with the first one to
     * about a millisecond, and then the first fades into it. Nothing is changed when any of that doesn't work out.
     */
    override suspend fun swap(
        videoId: String,
        to: ReadyCopy?,
    ): Swap =
        onMain {
            val item = deck.item?.takeIf { it.mediaId == videoId } ?: return@onMain Swap.LATER
            val from = deck.steady?.takeIf { it.isPlaying } ?: return@onMain Swap.LATER
            if (deck.msUntilNext() < SWAP_MS + 5000) return@onMain Swap.LATER
            swapping = true
            var built: PhoneDeck.Spare? = null
            var taken = false
            try {
                val spare = deck.build(videoId).also { built = it }
                val result = withTimeoutOrNull(SWAP_MS) { blend(from, spare, item.toMedia3MediaItem(), to) } ?: Swap.FAILED
                if (result == Swap.DONE) {
                    // Not inside the timeout: cancelled there, this would release the player that plays by then.
                    taken = true
                    deck.take(spare)
                }
                result
            } finally {
                swapping = false
                if (!taken) {
                    built?.player?.release()
                    if (deck.isAlone(from)) from.volume = deck.volume
                }
            }
        }

    private suspend fun blend(
        from: ExoPlayer,
        spare: PhoneDeck.Spare,
        item: MediaItem,
        to: ReadyCopy?,
    ): Swap {
        val player = spare.player
        val voice = media.voiceOf(player)
        val seeks = from.seeks()

        fun undisturbed() = deck.steady === from && from.isPlaying && from.seeks() == seeks

        player.volume = 0f
        // One session for both, so the system's equalizer and the volume normalisation stay on.
        player.audioSessionId = from.audioSessionId
        player.playbackParameters = from.playbackParameters
        player.skipSilenceEnabled = from.skipSilenceEnabled
        val source = if (to != null) media.sources.playing(item, to) else media.youtube(item)
        player.setMediaSource(source, from.currentPosition + LEAD_MS)
        voice?.processor?.mute()
        player.prepare()
        while (player.playbackState != Player.STATE_READY) {
            if (player.playerError != null) return Swap.FAILED
            if (!undisturbed()) return Swap.LATER
            delay(POLL_MS)
        }
        while (from.currentPosition < player.currentPosition) {
            if (!undisturbed()) return Swap.LATER
            delay(POLL_MS)
        }
        player.play()

        val fromVoice = media.voiceOf(from)
        var off: Double
        var tries = 0
        while (true) {
            delay(SETTLE_MS)
            off = InStep.offSec(from, fromVoice, player, voice, ::undisturbed) ?: return if (player.playerError != null) Swap.FAILED else Swap.LATER
            if (abs(off) < IN_STEP_SEC || tries == MAX_TRIES) break
            tries++
            InStep.correct(player, voice, off)
        }
        Logger.i(TAG, "${to ?: "YouTube"} is %.1f ms off after %d corrections".format(off * 1000, tries))
        if (abs(off) > CLOSE_ENOUGH_SEC) return Swap.FAILED

        voice?.processor?.open()
        // What was silenced is still on its way to the speaker.
        delay(SETTLE_MS)
        for (step in 1..FADE_STEPS) {
            if (!undisturbed() || player.playerError != null) return Swap.LATER
            val part = step / FADE_STEPS.toFloat()
            player.volume = deck.volume * part
            from.volume = deck.volume * (1 - part)
            delay(FADE_STEP_MS)
        }
        return if (undisturbed()) Swap.DONE else Swap.LATER
    }

    /** Changes with every seek, and with nothing else while a song plays. */
    private fun ExoPlayer.seeks(): Int = media.voiceOf(this)?.processor?.flushes ?: 0

    private suspend fun trackOf(
        item: GenericMediaItem,
        durationMs: Long,
    ): Track {
        val meta = item.metadata
        val song =
            Song(
                id = item.mediaId,
                title = meta.title.orEmpty(),
                artist = meta.artist.orEmpty(),
                durationSec = durationMs.takeIf { it > 0 }?.let { it / 1000.0 },
                album = meta.albumTitle,
                isVideo = item.isVideo(),
            )
        val usable = !system.isOwnFile(item.mediaId) && !deck.isOffLimits(item) && !media.isDownloaded(item.mediaId)
        return Track(song, usable, media.youtubeKbps(item.mediaId))
    }

    private suspend fun <T> onMain(work: suspend () -> T): T = withContext(Dispatchers.Main.immediate) { work() }

    private companion object {
        const val TAG = "Addons"
        const val SWAP_MS = 25_000L

        /** Time for the second player to open the song before the first one gets there. */
        const val LEAD_MS = 1500L
        const val POLL_MS = 10L
        const val SETTLE_MS = 1200L
        const val MAX_TRIES = 4
        const val IN_STEP_SEC = 0.0015
        const val CLOSE_ENOUGH_SEC = 0.012
        const val FADE_STEPS = 12
        const val FADE_STEP_MS = 10L
        val DECODING =
            setOf(
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            )
    }
}

/** How far two players of the same song are apart, as heard, and how the silent one is moved. */
@OptIn(UnstableApi::class)
private object InStep {
    private const val READINGS = 25

    /** [b] is this much ahead of [a]: the median of many readings, or null when [undisturbed] no longer holds. */
    suspend fun offSec(
        a: ExoPlayer,
        aVoice: AutomixVoice?,
        b: ExoPlayer,
        bVoice: AutomixVoice?,
        undisturbed: () -> Boolean,
    ): Double? {
        val speed = a.playbackParameters.speed
        val seen = ArrayList<Double>()
        while (seen.size < READINGS) {
            delay(20)
            if (!undisturbed() || b.playerError != null) return null
            if (!b.isPlaying) continue
            // Reading the positions also makes both voices note what is heard now.
            val plain = (b.currentPosition - a.currentPosition) / 1000.0
            val x = aVoice?.heard
            val y = bVoice?.heard
            seen += if (x != null && y != null) (y.songUs - x.songUs) / 1e6 + (x.nanos - y.nanos) / 1e9 * speed else plain
        }
        return seen.sorted()[READINGS / 2]
    }

    suspend fun correct(
        player: ExoPlayer,
        voice: AutomixVoice?,
        off: Double,
    ) {
        val rate = voice?.processor?.sampleRate ?: 0
        if (voice != null && rate > 0) {
            voice.processor.shift(-Math.round(off * rate))
        } else if (off > 0) {
            // A sound the voice can't count, such as more than two channels, waits instead.
            player.pause()
            delay((off * 1000 / player.playbackParameters.speed).toLong())
            player.play()
        } else {
            player.seekTo(player.currentPosition + Math.round(-off * 1000) + 60)
        }
    }
}
