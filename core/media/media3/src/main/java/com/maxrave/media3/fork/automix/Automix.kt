/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork.automix

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import com.maxrave.domain.fork.MixWindow
import com.maxrave.domain.fork.SavedLyrics
import com.maxrave.logger.Logger
import fork.automix.mix.DecodedPart
import fork.automix.mix.IncomingSong
import fork.automix.mix.OnePlayerMixer
import fork.automix.mix.SongPart
import fork.automix.mix.SongParts
import fork.automix.plan.ForkSongSpeed
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2Moves
import fork.automix.plan.ForkV2OverrideStore
import fork.automix.plan.ForkV2Playing
import fork.automix.plan.ForkV2Transition
import java.util.WeakHashMap
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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

    /** [of]: the pair and what it was planned by. */
    private class Mix(val of: String, val from: ExoPlayer, val voice: AutomixVoice, val transition: ForkV2Transition) {
        var mixer: OnePlayerMixer? = null
        var decoder: SilentDecoder? = null
        var decoding: DecodedPart? = null
        val waiting = ArrayDeque<DecodedPart>()
        var armed = false
    }

    /** The mix that Preview made ready: it stays through the jump to it, and is played as it was planned. */
    private var early: Mix? = null
    private var told: ForkV2Playing.Mix? = null

    private val voices = WeakHashMap<ExoPlayer, AutomixVoice>()
    private var planning: Job? = null
    private var asked: String? = null // the pair last planned, so a refusal isn't asked for again and again
    private var askedAt = 0
    private var lyricsAt = 0
    private var edits = 0 // the saved transitions as they were then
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
        if (voice == null || item == null || !plainSpeed || voice.processor.sampleRate == 0) {
            asked = null // planned again once there is a next song, or the plain speed
            ForkV2Automix.noMix()
            return drop()
        }
        // an edit while the next song is already heard is for the next time: this mix plays on
        if (!nextHeard(player)) edits = ForkV2OverrideStore.changes.value
        val of = of(fromId, item.mediaId, edits)
        val key = "$of#${voice.processor.flushes}"
        if (key != asked || outOfDate(fromId, item.mediaId)) {
            drop()
            if (!mayPlan) {
                asked = null
                return Turn.NONE
            }
            asked = key
            askedAt = analysed()
            lyricsAt = SavedLyrics.stampOf(fromId, item.mediaId)
            plan(key, of, player, voice, fromId, item.mediaId)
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
                m.decoding?.ready == true && m.waiting.isNotEmpty() -> decodeNext(m, item)
            }
            return Turn.HOLD
        }
        if (!voice.processor.holdsMix) return giveUp("armed too late")
        if (at < sec(mixer.entryFrame, mixer)) return Turn.HOLD
        mixing = true
        early = null // it is played once
        told?.second = { heardFrame(m.voice, mixer).takeIf { it != Long.MIN_VALUE }?.let { OnePlayerMixer.START_SEC + (it - mixer.startFrame) / (mixer.rate * mixer.pace) } }
        told?.heard = true
        scope.launch { untilOver(m, mixer) }
        return Turn.START
    }

    /** Says when the mix's window has ended: what follows until [handOver] is done isn't shown. */
    private suspend fun untilOver(m: Mix, mixer: OnePlayerMixer) {
        val end = mixer.startFrame + ((m.transition.overAt - OnePlayerMixer.START_SEC) * mixer.rate * mixer.pace).toLong()
        while (mixing && mix === m && heardFrame(m.voice, mixer) < end) delay(SHOWN_MS)
        if (mixing && mix === m) MixWindow.ends()
    }

    /** The next song sounds under the playing one, which is still the one shown. */
    private fun nextHeard(player: ExoPlayer): Boolean {
        val mixer = mix?.takeIf { it.from === player && it.armed }?.mixer ?: return false
        return player.currentPosition / 1000.0 >= sec(mixer.heardFrame, mixer)
    }

    private fun of(fromId: String, toId: String, edits: Int = ForkV2OverrideStore.changes.value) = "$fromId>$toId#$edits#${ForkSongSpeed.key(fromId, toId)}"

    /** Makes [transition] from [player]'s song into [item] ready now, to be played after a jump to it. Also while paused. */
    suspend fun prepare(player: ExoPlayer, fromId: String, item: MediaItem, transition: ForkV2Transition): Boolean {
        val voice = voices[player]
        if (mixing || voice == null || voice.processor.sampleRate == 0) return false
        val of = of(fromId, item.mediaId)
        fun fits(m: Mix?) = m != null && m.from === player && m.of == of && m.transition.isAs(transition) && m.mixer?.fresh != false
        val m = early?.takeIf(::fits) ?: mix?.takeIf(::fits) ?: Mix(of, player, voice, transition)
        if (early !== m) letGoOfEarly()
        if (mix !== m) {
            drop() // a phone has little room for a second mix
            asked = null
        }
        early = m
        if (m.mixer == null) decode(m, item)
        while (early === m) {
            val mixer = m.mixer
            if (mixer?.ready == true) return true
            if (mixer == null || m.decoder?.failed != null) {
                letGoOfEarly()
                return false
            }
            if (m.decoding?.ready == true && m.waiting.isNotEmpty()) decodeNext(m, item)
            delay(POLL_MS)
        }
        return false
    }

    /** Lets go of what [prepare] made, unless it is about to be played. */
    fun forget() {
        if (early === mix) early = null else letGoOfEarly()
    }

    private fun letGoOfEarly() {
        val m = early ?: return
        early = null
        if (m !== mix) m.decoder?.release()
    }

    private fun ForkV2Transition.isAs(other: ForkV2Transition) =
        mix.takeoverSong == other.mix.takeoverSong && plan.mixOutTrackTime == other.plan.mixOutTrackTime &&
            plan.mixInTrackTime == other.plan.mixInTrackTime && plan.durationSec == other.plan.durationSec

    /** An analysis or lyrics of the pair have come since it was planned. A mix whose sound is being made ready stays as it is. */
    private fun outOfDate(fromId: String, toId: String): Boolean {
        if (mix?.mixer != null) return false
        return (missing && analysed() != askedAt) || ((mix != null || planning?.isActive == true) && SavedLyrics.stampOf(fromId, toId) != lyricsAt)
    }

    private fun plan(key: String, of: String, player: ExoPlayer, voice: AutomixVoice, fromId: String, toId: String) {
        val pos = player.currentPosition / 1000.0
        val duration = player.duration / 1000.0
        if (duration <= 0) {
            asked = null
            return
        }
        val ready = early?.takeIf { it.from === player && it.of == of && it.mixer?.fresh != false && pos < it.transition.mix.takeoverSong - READY_SEC }
        if (ready != null) {
            ready.armed = false
            ForkV2Automix.tellLater(fromId, ForkV2OverrideStore.get(fromId, toId))
            return use(ready, fromId, toId)
        }
        letGoOfEarly()
        planning =
            scope.launch {
                missing = true
                val next = async { analysis(toId) }
                val from = analysis(fromId)
                val to = next.await()
                val pos = player.currentPosition / 1000.0 // it played on meanwhile
                missing = from == null || to == null
                val saved = ForkV2OverrideStore.get(fromId, toId).takeIf { !missing || on() }
                val t = withContext(Dispatchers.Default) { runCatching { ForkV2Automix.planPlayed(fromId, toId, from, to, duration, pos, saved) } }
                t.onFailure { Logger.w(TAG, "no plan for $key: $it") }
                if (asked != key) return@launch
                val transition = t.getOrNull() ?: return@launch ForkV2Automix.noMix()
                Logger.i(TAG, "plan $key: $transition")
                val speed = player.playbackParameters.speed
                if (abs(transition.pace - speed) > 1e-4) {
                    Logger.w(TAG, "no mix: planned at x${transition.pace}, but the song plays at x$speed")
                    return@launch ForkV2Automix.noMix()
                }
                use(Mix(of, player, voice, transition), fromId, toId)
            }
    }

    private fun use(planned: Mix, fromId: String, toId: String) {
        mix = planned
        told = ForkV2Playing.Mix(fromId, toId, planned.transition, ForkV2OverrideStore.get(fromId, toId)).also { ForkV2Playing.now = it }
    }

    private fun decode(m: Mix, item: MediaItem) {
        val rate = m.voice.processor.sampleRate
        val parts = SongParts(m.transition)
        val seconds = parts.seconds
        val memory = Runtime.getRuntime()
        val free = memory.maxMemory() - (memory.totalMemory() - memory.freeMemory()) - SPARE_BYTES
        if (seconds * rate * 8 > minOf(MAX_BYTES, free)) {
            giveUp("the mix is too long to hold (${seconds.toInt()} s at $rate Hz)")
            return
        }
        fun room(part: SongPart) = DecodedPart(part, IncomingSong(rate, part.seconds))
        m.mixer =
            try {
                val incoming = room(parts.incoming)
                val others = parts.others.map(::room)
                m.waiting += others + incoming
                OnePlayerMixer(m.transition, rate, incoming.song, others)
            } catch (e: OutOfMemoryError) {
                giveUp("too little memory for the mix")
                return
            }
        decodeNext(m, item)
    }

    /** One part after the other: a phone has few decoders. */
    private fun decodeNext(m: Mix, next: MediaItem) {
        m.decoder?.release()
        m.decoder = null
        val part = m.waiting.removeFirstOrNull() ?: return
        val item = if (part.part.outgoing) m.from.currentMediaItem ?: return else next
        m.decoding = part
        m.decoder = SilentDecoder(context, sources, item, IntoMix(part.song), part.part.from)
    }

    /** The moment of the playing song where the planned mix begins, 0 while that is still being worked out, or null without one. */
    val takeoverMs: Long? get() = mix?.let { (it.transition.mix.takeoverSong * 1000).toLong() } ?: 0L.takeIf { planning?.isActive == true }

    /** Where the incoming song's own player starts, or null outside a mix. */
    val incomingStartMs: Long? get() = mix?.takeIf { mixing }?.let { (it.transition.incomingCue * 1000).toLong() }

    /** Keeps [player] silent from the next sound it makes ready on (a seek drops what it has): its song is heard from the mix. */
    fun mute(player: ExoPlayer) {
        next = voices[player]?.also { it.processor.mute() }
    }

    /**
     * Gets [player] in step with the song as the mix plays it and hands over to it. While [player] still loads, the mix
     * plays on; [player] then goes on from where the mix is, or has ended. Returns when only [player] is heard,
     * or when the mix is gone (a seek, an error): then [player] is heard at once.
     */
    suspend fun handOver(player: ExoPlayer) {
        // (cancel: [player] may be muted already)
        val m = mix ?: return cancel()
        val mixer = m.mixer ?: return cancel()
        val from = m.voice
        val to = next ?: return cancel()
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
                if (abs(off) > SEEK_SEC) {
                    player.seekTo((songSec(heardFrame(from, mixer), mixer) * 1000).toLong() + START_MS)
                    tries++
                    delay(SETTLE_MS)
                    continue
                }
                to.processor.shift(-Math.round(off * to.processor.sampleRate))
                tries++
                delay(SETTLE_MS)
            }
            val rate = to.processor.sampleRate
            if (!alive()) return
            val behind = to.heard?.let { it.songUs / 1e6 - songSec(heardFrame(from, mixer), mixer) }
            if (rate == 0 || !player.isPlaying || behind == null || abs(behind) > SEEK_SEC) {
                val end = maxOf(mixer.position, mixer.lastFrame - mixer.rate / 2)
                Logger.w(TAG, "the next song still loads at the mix's end")
                player.seekTo((songSec(end, mixer) * 1000).toLong())
                mixer.handOver(end)
                var heard = heardFrame(from, mixer)
                while (alive() && heard < end + mixer.fadeFrames) {
                    delay(POLL_MS)
                    heard = maxOf(heard, heardFrame(from, mixer))
                }
                // it may have loaded meanwhile and played on, muted
                val upTo = if (heard > 0) minOf(heard, end) else end
                backTo(songSec(upTo, mixer), player.currentPosition / 1000.0)?.let { player.seekTo((it * 1000).toLong()) }
                return
            }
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
        var openedAt = System.nanoTime()
        while (seen.size < READINGS) {
            if (!from.processor.holdsMix || lastCall(mixer) < 0) return null
            delay(POLL_MS)
            // an error while it loads: once more, as long as the mix plays
            if (opensAgain(b.playerError != null, a.playWhenReady, System.nanoTime() - openedAt)) {
                openedAt = System.nanoTime()
                Logger.i(TAG, "the next song is opened again: ${b.playerError?.errorCodeName}")
                b.prepare()
            }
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
        ForkV2Automix.noMix()
        asked = null
        missing = false
        next?.processor?.open()
        next = null
        mixing = false
        drop()
        letGoOfEarly()
    }

    private fun giveUp(why: String): Turn {
        Logger.w(TAG, "no mix: $why")
        ForkV2Automix.noMix()
        letGoOfEarly()
        return drop()
    }

    private fun drop(): Turn {
        planning?.cancel()
        planning = null
        mix?.let {
            it.voice.processor.cancel()
            if (it !== early) it.decoder?.release()
        }
        mix = null
        if (ForkV2Playing.now === told) ForkV2Playing.now = null
        told = null
        return Turn.NONE
    }

    /** The next song's second playing at [frame] of a mix that has settled. */
    private fun songSec(frame: Long, mixer: OnePlayerMixer) = (mixer.incomingAt(frame) ?: 0.0) / mixer.rate

    private fun sec(frame: Long, mixer: OnePlayerMixer) = frame.toDouble() / mixer.rate

    private companion object {
        const val TAG = "Automix"
        const val DECODE_AHEAD_SEC = 45.0
        const val MAX_BYTES = 64_000_000L

        /** A mix that is ready is still armed so long before it is heard. */
        const val READY_SEC = 1.0

        /** Left to the rest of the app. */
        const val SPARE_BYTES = 24_000_000L
        const val POLL_MS = 20L

        /** How often it is looked whether the mix's window has ended. */
        const val SHOWN_MS = 50L
        const val READINGS = 25
        const val MEASURE_MS = 800L
        const val SETTLE_MS = 1200L
        const val MAX_TRIES = 4
        const val IN_STEP_SEC = 0.0015

        /** Further off than this, the player jumps instead of dropping what it has. */
        const val SEEK_SEC = 0.5

        /** A player's jump takes about this long. */
        const val START_MS = 150L
    }
}
