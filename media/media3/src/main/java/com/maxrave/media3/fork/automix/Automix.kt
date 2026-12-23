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
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import com.maxrave.domain.fork.SavedLyrics
import com.maxrave.logger.Logger
import fork.automix.mix.IncomingSong
import fork.automix.mix.OnePlayerMixer
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2Moves
import fork.automix.plan.ForkV2OverrideStore
import fork.automix.plan.ForkV2Transition
import java.util.WeakHashMap
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Automix v2 on Android: the whole mix is played inside the outgoing song's player ([OnePlayerMixer]), so the two songs
 * share one sample counter. The incoming song's own player starts silently with the mix, is moved into step while
 * nobody hears it, and takes over once the song is back at its own speed.
 *
 * [tick] plans, decodes ahead and says when the mix starts; [handOver] runs the end of it. Whatever isn't ready in time
 * is given up and SimpMusic's own transition plays instead. Main thread only.
 */
@OptIn(UnstableApi::class)
internal class Automix(
    private val context: Context,
    private val scope: CoroutineScope,
    private val sources: MediaSource.Factory,
    private val analysis: suspend (mediaId: String) -> ForkV2Analysis?,
    /** "Mix on the beat" is on: a saved mix then plays also without an [analysis]. */
    private val on: () -> Boolean = { true },
    /** Goes up when an [analysis] arrives; a pair that had none is then planned again. */
    private val analysed: () -> Int = { 0 },
) {
    enum class Turn {
        /** No mix: SimpMusic's own transition decides. */
        NONE,

        /** A mix is planned: hold SimpMusic's transition back. */
        HOLD,

        /** The next song has just been heard for the first time. */
        START,
    }

    private class Mix(val key: String, val from: ExoPlayer, val voice: AutomixVoice, val transition: ForkV2Transition) {
        var mixer: OnePlayerMixer? = null
        var decoder: SilentDecoder? = null
        var armed = false
    }

    private val voices = WeakHashMap<ExoPlayer, AutomixVoice>()
    private var planning: Job? = null
    private var asked: String? = null // the pair last planned, so a refusal isn't asked for again and again
    private var askedAt = 0
    private var lyricsAt = 0
    private var missing = false // an analysis was missing then
    private var mix: Mix? = null
    private var next: AutomixVoice? = null

    /** Between [Turn.START] and the hand-over: both players belong to the mix. */
    var mixing = false
        private set

    fun register(player: ExoPlayer, voice: AutomixVoice) {
        voices[player] = voice
    }

    /**
     * Asked at every position update while a transition from [player]'s song would be allowed. No new mix is planned
     * without [mayPlan]: an addon's copy is taking over, and the mix would begin in a player that is about to go.
     */
    fun tick(player: ExoPlayer, fromId: String, item: MediaItem?, plainSpeed: Boolean, mayPlan: Boolean = true): Turn {
        val voice = voices[player]
        if (voice == null || item == null || !plainSpeed || voice.processor.sampleRate == 0) return drop()
        val key = "$fromId>${item.mediaId}#${voice.processor.flushes}#${ForkV2OverrideStore.changes.value}"
        if (key != asked || outOfDate()) {
            drop()
            if (!mayPlan) {
                asked = null
                return Turn.NONE
            }
            asked = key
            askedAt = analysed()
            lyricsAt = SavedLyrics.changes.value
            plan(key, player, voice, fromId, item.mediaId)
        }
        val m = mix ?: return if (planning?.isActive == true) Turn.HOLD else Turn.NONE
        val at = player.currentPosition / 1000.0
        val mixer = m.mixer
        if (mixer == null) {
            if (at >= m.transition.mix.takeoverSong - DECODE_AHEAD_SEC) decode(m, item)
            return if (mix == null) Turn.NONE else Turn.HOLD
        }
        if (!m.armed) {
            val failed = m.decoder?.failed
            when {
                failed != null -> return giveUp("the next song can't be decoded: $failed")
                mixer.ready -> {
                    m.decoder?.release()
                    m.decoder = null
                    m.armed = voice.processor.arm(mixer)
                    if (!m.armed) return giveUp("the output's rate changed")
                    Logger.i(TAG, "armed: takes over at ${sec(mixer.startFrame, mixer)} s, next song heard at ${sec(mixer.entryFrame, mixer)} s")
                }
                at > sec(mixer.listenFrame, mixer) -> return giveUp("the next song wasn't decoded in time")
            }
            return Turn.HOLD
        }
        if (!voice.processor.holdsMix) return giveUp("armed too late")
        if (at < sec(mixer.entryFrame, mixer)) return Turn.HOLD
        mixing = true
        return Turn.START
    }

    /** An analysis or lyrics have come since the pair was planned. A mix whose sound is being made ready stays as it is. */
    private fun outOfDate(): Boolean {
        if (mix?.mixer != null) return false
        return (missing && analysed() != askedAt) || ((mix != null || planning?.isActive == true) && SavedLyrics.changes.value != lyricsAt)
    }

    private fun plan(key: String, player: ExoPlayer, voice: AutomixVoice, fromId: String, toId: String) {
        val pos = player.currentPosition / 1000.0
        val duration = player.duration / 1000.0
        if (duration <= 0) {
            asked = null
            return
        }
        planning =
            scope.launch {
                missing = true
                val from = analysis(fromId)
                val to = analysis(toId)
                missing = from == null || to == null
                val saved = ForkV2OverrideStore.get(fromId, toId).takeIf { !missing || on() }
                val t = withContext(Dispatchers.Default) { runCatching { ForkV2Automix.planPlayed(fromId, toId, from, to, duration, pos, saved) } }
                t.onFailure { Logger.w(TAG, "no plan for $key: $it") }
                val transition = t.getOrNull() ?: return@launch
                if (asked != key) return@launch
                Logger.i(TAG, "plan $key: $transition")
                val speed = player.playbackParameters.speed
                if (abs(transition.pace - speed) > 1e-4) {
                    Logger.w(TAG, "no mix: planned at x${transition.pace}, but the song plays at x$speed")
                    return@launch
                }
                mix = Mix(key, player, voice, transition)
            }
    }

    private fun decode(m: Mix, item: MediaItem) {
        val rate = m.voice.processor.sampleRate
        val seconds = m.transition.incomingLast - m.transition.incomingFirst + OnePlayerMixer.PRE_ROLL_SEC + OnePlayerMixer.HAND_OVER_ROOM_SEC + 2
        val memory = Runtime.getRuntime()
        val free = memory.maxMemory() - (memory.totalMemory() - memory.freeMemory()) - SPARE_BYTES
        if (seconds * rate * 8 > minOf(MAX_BYTES, free)) {
            giveUp("the mix is too long to hold (${seconds.toInt()} s at $rate Hz)")
            return
        }
        val (song, mixer) =
            try {
                IncomingSong(rate, seconds).let { it to OnePlayerMixer(m.transition, rate, it) }
            } catch (e: OutOfMemoryError) {
                giveUp("too little memory for the mix")
                return
            }
        m.mixer = mixer
        m.decoder = SilentDecoder(context, sources, item, IntoMix(song), mixer.incomingFrom)
    }

    /** The moment of the playing song where the planned mix begins, 0 while that is still being worked out, or null without one. */
    val takeoverMs: Long? get() = mix?.let { (it.transition.mix.takeoverSong * 1000).toLong() } ?: 0L.takeIf { planning?.isActive == true }

    /** Where the incoming song's own player starts, or null outside a mix. */
    val incomingStartMs: Long? get() = mix?.takeIf { mixing }?.let { (it.transition.incomingCue * 1000).toLong() }

    /** Keeps [player] silent: its song is heard from the mix. */
    fun mute(player: ExoPlayer) {
        next = voices[player]?.also { it.processor.mute() }
    }

    /**
     * Gets [player] in step with the song as the mix plays it and hands over to it. Returns when only [player] is heard,
     * or when the mix is gone (a seek, an error): then [player] is heard at once.
     */
    suspend fun handOver(player: ExoPlayer) {
        val m = mix ?: return
        val mixer = m.mixer ?: return
        val from = m.voice
        val to = next ?: return
        fun alive() = from.processor.holdsMix
        try {
            while (alive() && heardFrame(from, mixer) < mixer.settledFrame + mixer.rate / 10) delay(POLL_MS)
            if (alive()) ForkV2Moves.ended(m.transition, m.transition.plan, reachedEnd = true)
            if (mixer.incomingAt(0) == null) return
            var tries = 0
            while (alive() && tries < MAX_TRIES && lastCall(mixer) > SETTLE_MS + MEASURE_MS) {
                val off = offSec(from, to, mixer, m.from, player) ?: break
                Logger.i(TAG, "next song's player is %+.2f ms off the mix".format(off * 1000))
                if (abs(off) < IN_STEP_SEC) break
                to.processor.shift(-Math.round(off * to.processor.sampleRate))
                tries++
                delay(SETTLE_MS)
            }
            val rate = to.processor.sampleRate
            if (!alive() || rate == 0) return
            var at = mixer.position + mixer.rate / 4
            // its player has already passed that moment towards the speaker: a later one
            val ahead = to.processor.head.toDouble() / rate - songSec(at, mixer) + 0.1
            if (ahead > 0) at += (ahead * mixer.rate).toLong()
            to.processor.openAt(Math.round(songSec(at, mixer) * rate))
            mixer.handOver(at)
            Logger.i(TAG, "hands over at ${songSec(at, mixer)} s of the next song after $tries corrections")
            while (alive() && heardFrame(from, mixer) < at + mixer.fadeFrames * 2) delay(POLL_MS)
        } finally {
            cancel()
        }
    }

    /** Milliseconds until the decoded part of the next song runs out. */
    private fun lastCall(mixer: OnePlayerMixer) = ((mixer.lastFrame - mixer.position) * 1000 / mixer.rate / mixer.pace).toLong() - 1000

    private fun heardFrame(voice: AutomixVoice, mixer: OnePlayerMixer): Long =
        voice.heard?.let { it.songUs * mixer.rate / 1_000_000 } ?: Long.MIN_VALUE

    /** How far [to] is ahead of the same song in the mix, both as heard: the median of many readings. */
    private suspend fun offSec(from: AutomixVoice, to: AutomixVoice, mixer: OnePlayerMixer, a: ExoPlayer, b: ExoPlayer): Double? {
        val seen = ArrayList<Double>()
        val speed = b.playbackParameters.speed
        var playing = 0
        while (seen.size < READINGS) {
            if (!from.processor.holdsMix || lastCall(mixer) < 0) return null
            delay(POLL_MS)
            // a player that has just started reports by estimate: let its clock settle
            playing = if (a.isPlaying && b.isPlaying) playing + 1 else 0
            val x = from.heard
            val y = to.heard
            if (playing < 10 || x == null || y == null) continue
            val inMix = songSec(x.songUs * mixer.rate / 1_000_000, mixer)
            seen += y.songUs / 1e6 + (x.nanos - y.nanos) / 1e9 * speed - inMix
        }
        return seen.sorted()[READINGS / 2]
    }

    /** Ends whatever is planned or playing; the incoming song's player is heard from now on. */
    fun cancel() {
        asked = null
        missing = false
        next?.processor?.open()
        next = null
        mixing = false
        drop()
    }

    private fun giveUp(why: String): Turn {
        Logger.w(TAG, "no mix: $why")
        return drop()
    }

    private fun drop(): Turn {
        planning?.cancel()
        planning = null
        mix?.let {
            it.voice.processor.cancel()
            it.decoder?.release()
        }
        mix = null
        return Turn.NONE
    }

    /** The next song's second playing at [frame] of a mix that has settled. */
    private fun songSec(frame: Long, mixer: OnePlayerMixer) = (mixer.incomingAt(frame) ?: 0.0) / mixer.rate

    private fun sec(frame: Long, mixer: OnePlayerMixer) = frame.toDouble() / mixer.rate

    private companion object {
        const val TAG = "Automix"
        const val DECODE_AHEAD_SEC = 45.0
        const val MAX_BYTES = 64_000_000L

        /** Left to the rest of the app. */
        const val SPARE_BYTES = 24_000_000L
        const val POLL_MS = 20L
        const val READINGS = 25
        const val MEASURE_MS = 800L
        const val SETTLE_MS = 1200L
        const val MAX_TRIES = 4
        const val IN_STEP_SEC = 0.0015
    }
}
