/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.fork.SavedLyrics
import com.maxrave.logger.Logger
import com.simpmusic.media_jvm.mpv.MpvPlayer
import fork.analysis.PcmFile
import fork.analysis.RenderedMix
import fork.analysis.at
import fork.automix.plan.ForkSongSpeed
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2Moves
import fork.automix.plan.ForkV2OverrideStore
import fork.automix.plan.ForkV2Transition
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Automix v2 on the PC. mpv can't mix two songs in one player, so the transition is rendered to a file ahead of time
 * ([RenderedMix]) and a third player plays it: it gets in step with the outgoing song while silent, takes over where
 * both play the same samples, and passes the sound on to the incoming song's own player the same way.
 *
 * [tick] plans and renders, [enter] is called when the incoming song is first heard, [handOver] runs the end. Whatever
 * isn't ready in time is given up and SimpMusic's own transition plays instead. For the adapter's service thread only.
 */
internal class MpvAutomix(
    private val scope: CoroutineScope,
    private val analysis: suspend (id: String) -> ForkV2Analysis?,
    /** Goes up when an [analysis] arrives; a pair that had none is then planned again. */
    private val analysed: () -> Int,
    private val decode: suspend (GenericMediaItem, File) -> PcmFile?,
    /** How loud a song plays under "Normalize volume", 1 for as it is. */
    private val gain: suspend (id: String) -> Double,
    /** A player with the user's sound settings, holding this file paused and silent. */
    private val open: (File, startSec: Double) -> MpvPlayer?,
    private val temporary: File,
    /** Makes the incoming song the playing one; its transition then calls [handOver]. */
    private val enter: () -> Unit,
) {
    private var asked: String? = null
    private var askedAt = 0
    private var lyricsAt = 0
    private var missing = false
    private var job: Job? = null
    private var rendered: RenderedMix? = null
    private var transition: ForkV2Transition? = null
    private var leaving: MpvPlayer? = null
    private var number = 0
    private var seenAt = 0.0
    private var seenPos = 0.0

    /** The player with the mix, while there is one: volume and output changes go to it too. */
    var player: MpvPlayer? = null
        private set

    /** The mix is what is heard; the outgoing song's own player runs on silently. */
    var heard = false
        private set

    /** From the incoming song's entry to the end of the hand-over. */
    var mixing = false
        private set

    /** The moment of the playing song where the mix's player joins it, 0 while that is still being worked out, or null without a mix. */
    val startsAtMs: Long?
        get() = transition?.let { ((it.mix.takeoverSong - RenderedMix.LEAD_SEC) * 1000).toLong() } ?: 0L.takeIf { job?.isActive == true }

    val incomingStartMs: Long? get() = transition?.takeIf { mixing }?.let { (it.incomingCue * 1000).toLong() }

    /** The second of the incoming song that is heard, or was when its mix ended. Its own player may still load. */
    var incomingSec: Double? = null
        get() {
            val mix = rendered?.takeIf { mixing } ?: return field
            field = mix.incomingAt(if (ended) mix.end else player?.heardSecond?.takeIf { it > 0 } ?: return field)
            return field
        }
        private set

    /** The mix is over, and what is heard is silence unless the incoming song's own player plays. */
    val ended: Boolean get() = mixing && player?.run { heardSecond == 0.0 && time == 0L } != false

    /**
     * Asked at every position update while a transition from [current]'s song would be allowed. True: a mix is planned or
     * playing, so SimpMusic's own transition waits. No new mix is planned without [mayPlan]: an addon's copy is taking
     * over, and the mix would begin beside a player that is about to go.
     */
    fun tick(current: MpvPlayer, from: GenericMediaItem, to: GenericMediaItem?, plainSpeed: Boolean, mayPlan: Boolean = true): Boolean {
        if (to == null || !plainSpeed) return drop()
        val key = "${from.mediaId}>${to.mediaId}#${ForkV2OverrideStore.changes.value}#${current.songSpeed}#${ForkSongSpeed.key(from.mediaId, to.mediaId)}"
        val pos = current.time / 1000.0
        val duration = current.length / 1000.0
        if (duration <= 0) return drop()
        val now = System.nanoTime() / 1e9
        if (now - seenAt < 1 && abs(pos - seenPos - (now - seenAt)) > JUMP_SEC && !heard) asked = null
        seenAt = now
        seenPos = pos
        if (leaving !== current || key != asked || outOfDate(pos)) {
            drop()
            if (!mayPlan) {
                asked = null
                return false
            }
            leaving = current
            asked = key
            askedAt = analysed()
            lyricsAt = SavedLyrics.changes.value
            job = scope.launch { run(key, current, from, to, duration) }
        }
        if (mixing) return true
        val takeover = transition?.mix?.takeoverSong
        if (!heard && takeover != null && pos > takeover + 1) {
            Logger.w(TAG, "no mix: not ready in time")
            return drop()
        }
        return job?.isActive == true
    }

    /** An analysis or lyrics have come since the pair was planned. A mix that is being rendered or played stays as it is. */
    private fun outOfDate(pos: Double): Boolean {
        val takeover = transition?.mix?.takeoverSong
        if (takeover != null && pos >= takeover - PREPARE_SEC) return false
        return (missing && analysed() != askedAt) || (job?.isActive == true && SavedLyrics.changes.value != lyricsAt)
    }

    private suspend fun run(key: String, current: MpvPlayer, fromItem: GenericMediaItem, toItem: GenericMediaItem, duration: Double) {
        try {
            missing = true
            val from = analysis(fromItem.mediaId)
            val to = analysis(toItem.mediaId)
            missing = from == null || to == null
            val saved = ForkV2OverrideStore.get(fromItem.mediaId, toItem.mediaId)
            val planned =
                withContext(Dispatchers.Default) {
                    runCatching { ForkV2Automix.planPlayed(fromItem.mediaId, toItem.mediaId, from, to, duration, current.time / 1000.0, saved) }
                }
            planned.onFailure { Logger.w(TAG, "no plan for $key: $it") }
            val plan = planned.getOrNull() ?: return stop()
            Logger.i(TAG, "plan $key: $plan")
            if (abs(plan.pace - current.songSpeed) > 1e-4) {
                Logger.w(TAG, "no mix: planned at x${plan.pace}, but the song plays at x${current.songSpeed}")
                return stop()
            }
            transition = plan
            while (current.time / 1000.0 < plan.mix.takeoverSong - PREPARE_SEC) delay(200)
            val mix = render(plan, fromItem, toItem) ?: return stop()
            rendered = mix
            lead(current, mix)
            if (mixing) return
        } catch (e: CancellationException) {
            throw e // [drop] has cleaned up
        } catch (e: Exception) {
            Logger.w(TAG, "no mix: $e")
        }
        current.setFadeGain(1.0)
        stop()
    }

    /** The user paused or sought: the next [tick] plans anew. */
    private fun askAgain() {
        asked = null
    }

    private suspend fun render(plan: ForkV2Transition, from: GenericMediaItem, to: GenericMediaItem): RenderedMix? {
        temporary.mkdirs()
        val n = number++
        val a = decode(from, File(temporary, "mix$n-from.pcm")) ?: return null.also { Logger.w(TAG, "no mix: ${from.mediaId} can't be decoded") }
        a.use {
            val b = decode(to, File(temporary, "mix$n-to.pcm")) ?: return null.also { Logger.w(TAG, "no mix: ${to.mediaId} can't be decoded") }
            b.use {
                val file = File(temporary, "mix$n.wav")
                val first = a.at(gain(from.mediaId))
                val second = b.at(gain(to.mediaId))
                val started = System.currentTimeMillis()
                val mix =
                    try {
                        val job = currentCoroutineContext()
                        withContext(Dispatchers.Default) { RenderedMix.render(first, second, plan, file) { job.ensureActive() } }
                    } catch (e: Throwable) {
                        file.delete() // also a half one, for want of room
                        throw e
                    }
                if (mix == null) file.delete()
                Logger.i(TAG, "rendered ${mix?.end} s in ${System.currentTimeMillis() - started} ms")
                return mix
            }
        }
    }

    /** Plays the mix silently beside the outgoing song, takes over from it, and waits for the incoming song's entry. */
    private suspend fun lead(current: MpvPlayer, mix: RenderedMix) {
        val out = HandleDeck(current)
        fun fileSecond() = out.position - mix.outgoingAtStart
        while (fileSecond() < 0 || current.isPaused) delay(50)
        val from = fileSecond() + HEAD_START_SEC
        val beside = open(mix.file, from) ?: return
        player = beside
        beside.songSpeed = mix.pace.toFloat()
        val deck = HandleDeck(beside)
        while (fileSecond() < from) delay(5)
        beside.play()
        val timeLeft = { fileSecond().let { if (it < 0) 0.0 else (mix.takeover - it) / mix.pace - 0.3 } } // none after a seek back
        InStep.bring(deck, ::fileSecond, timeLeft, stretched = mix.pace != 1.0) { Logger.i(TAG, "mix: $it") } ?: return Logger.w(TAG, "no mix: not in step in time")
        if (current.isPaused) return askAgain()
        heard = true // before the first step: [drop] then gives the outgoing song its sound back
        val end = current.length / 1000.0
        InStep.pass(out, deck)
        Logger.i(TAG, "the mix is heard from ${deck.position} s of it")
        while (deck.position < mix.entry) {
            // paused or sought: the outgoing song's own player is right again
            if (current.isReleased || current.isPaused || sought(out.position, deck.position + mix.outgoingAtStart, end)) return askAgain()
            delay(10)
        }
        mixing = true
        enter()
    }

    /**
     * Gets [incoming], playing silently since [enter], in step with its song in the mix and passes the sound on.
     * While [incoming] still loads, the mix plays on; [incoming] then goes on from where the mix is, or has ended.
     * Cancelled by the user's next, pause or seek: that holds for [incoming] too, so nothing is heard twice.
     */
    suspend fun handOver(incoming: MpvPlayer) {
        val mix = rendered ?: return
        val from = player?.let(::HandleDeck) ?: return
        val to = HandleDeck(incoming)
        var passed = false
        try {
            val there = !ended && InStep.reach(from, mix.settled) { player?.run { !isReleased && isPaused } == true }
            if (!there) Logger.w(TAG, "the mix stopped on the way")
            if (there) transition?.let { ForkV2Moves.ended(it, it.plan, reachedEnd = true) }
            val time = TimeLeft(mix.settled, mix.end, mix.pace) { from.position }
            val timeLeft = time::left
            if (!InStep.starts(to, timeLeft)) {
                Logger.w(TAG, "the next song still loads at the mix's end")
                passed = true
                if (!ended && !time.atEnd) { // it stands still: on from where it was heard
                    to.seek(incomingSec ?: mix.incomingAt(mix.end))
                    return InStep.pass(from, to)
                }
                to.seek(mix.incomingAt(mix.end))
                if (!ended && InStep.reach(from, mix.end - FADE_SEC) { false }) InStep.pass(from, to)
                return
            }
            val off = InStep.bring(to, { mix.incomingAt(from.position) }, timeLeft, stretched = mix.pace != 1.0 || incoming.songSpeed != 1f) { Logger.i(TAG, "next song: $it") }
            if (off == null) {
                Logger.w(TAG, "the next song's player didn't get in step")
                incomingSec?.let { if (abs(to.position - it) > LOST_SEC) to.seek(it) }
            }
            passed = true
            InStep.pass(from, to)
            Logger.i(TAG, "handed over at ${to.position} s of the next song")
        } finally {
            if (!passed && !incoming.isReleased) incomingSec?.let { if (abs(to.position - it) > LOST_SEC) to.seek(it) }
            leaving = null // stays silent: its player is on its way out
            cancel()
        }
    }

    /** Ends whatever is planned or playing. */
    fun cancel() {
        asked = null
        drop()
    }

    private fun drop(): Boolean {
        job?.cancel()
        job = null
        if (heard) leaving?.setFadeGain(1.0)
        missing = false
        mixing = false
        stop()
        return false
    }

    private fun stop() {
        transition = null
        heard = false
        player?.release()
        player = null
        rendered?.let { mix ->
            // Windows can't delete it before the player has let go
            scope.launch(Dispatchers.IO) {
                repeat(20) {
                    mix.close()
                    if (!mix.file.exists()) return@launch
                    delay(500)
                }
            }
        }
        rendered = null
    }

    private class HandleDeck(private val player: MpvPlayer) : Deck {
        override val position: Double get() = player.heardSecond

        override fun speed(x: Double) = player.catchUp(x.toFloat())

        override fun seek(second: Double) = player.seekTo((second * 1000).toLong())

        override fun gain(x: Double) = player.setFadeGain(x)
    }

    private companion object {
        const val TAG = "Automix"

        /** Decoding and rendering take some seconds, a slow connection more. */
        const val PREPARE_SEC = 75.0
        const val HEAD_START_SEC = 1.0
        const val JUMP_SEC = 1.5

        /** Before the mix's file ends: the passing on takes 80 ms, and the last bit is never reported. */
        const val FADE_SEC = 0.5
    }
}

private const val LOST_SEC = 0.15

/** How far a song's length may be off. */
private const val END_SEC = 1.0

/**
 * Whether the outgoing song's player, heard at second [own] of it (0: nowhere), was moved away from the mix, which plays
 * second [inMix]. A song that has ended before the next one enters is nowhere too: the mix plays on without it.
 */
internal fun sought(own: Double, inMix: Double, end: Double): Boolean =
    abs(own - inMix) > LOST_SEC && !(own == 0.0 && inMix > end - END_SEC)
