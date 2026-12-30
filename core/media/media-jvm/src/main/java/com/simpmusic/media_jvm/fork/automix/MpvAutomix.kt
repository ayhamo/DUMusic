/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.fork.MixWindow
import com.maxrave.domain.fork.SavedLyrics
import com.maxrave.domain.fork.SongPair
import com.maxrave.logger.Logger
import com.simpmusic.media_jvm.mpv.MpvPlayer
import fork.analysis.PcmFile
import fork.analysis.RenderedMix
import fork.analysis.at
import fork.automix.plan.ForkSongSpeed
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2Moves
import fork.automix.plan.ForkV2OverrideStore
import fork.automix.plan.ForkV2Playing
import fork.automix.plan.ForkV2Transition
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
    private var edits = 0 // the saved transitions as they were then
    private var missing = false
    private var job: Job? = null
    private var rendered: RenderedMix? = null
    private var transition: ForkV2Transition? = null
    private var leaving: MpvPlayer? = null
    private var number = 0
    private var seeksSeen = 0

    /** A mix's file, being made or there. [of]: what it was planned for, as [tick] asks. */
    private class Made(val of: String, val plan: ForkV2Transition, val file: Deferred<RenderedMix?>)

    private var made: Made? = null

    /** The mix that Preview made ready: it stays through the jump to it, and is played as it was planned. */
    private var early: Made? = null
    private val songs = SongsAhead(scope, decode, temporary)
    private var told: ForkV2Playing.Mix? = null

    /** The mix's player failed before the incoming song came in: nothing of that one was heard. */
    private var lost = false

    /** What to do once the mix no longer plays on in place of the outgoing song, whose player has ended or failed. */
    private var afterwards: (() -> Unit)? = null

    /** Leaves [act] for when the mix is given up. Forgotten when it goes on into the incoming song. */
    fun afterwards(act: () -> Unit) {
        afterwards = act
    }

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
            if (lost) return transition?.incomingCue
            field = mix.incomingAt(if (ended) mix.end else player?.heardSecond?.takeIf { it > 0 } ?: return field)
            return field
        }
        private set

    /** The mix is over, and what is heard is silence unless the incoming song's own player plays. */
    val ended: Boolean get() = mixing && (lost || player?.run { heardSecond == 0.0 && time == 0L } != false)

    /**
     * Asked at every position update while a transition from [current]'s song would be allowed. True: a mix is planned or
     * playing, so SimpMusic's own transition waits. No new mix is planned without [mayPlan]: an addon's copy is taking
     * over, and the mix would begin beside a player that is about to go.
     */
    fun tick(current: MpvPlayer, from: GenericMediaItem, to: GenericMediaItem?, plainSpeed: Boolean, mayPlan: Boolean = true): Boolean {
        if (to == null || !plainSpeed) {
            off() // planned again once there is a next song, or the plain speed
            return false
        }
        // an edit while the next song is already heard is for the next time: this mix plays on
        if (!nextHeard) edits = ForkV2OverrideStore.changes.value
        val key = keyOf(current, from, to, edits)
        val pos = current.time / 1000.0
        val duration = current.length / 1000.0
        if (duration <= 0) return drop()
        val seeks = current.seeks.get()
        if (seeks != seeksSeen && !heard) asked = null // sought: another part of the song may be left to mix
        seeksSeen = seeks
        if (leaving !== current || key != asked || outOfDate(pos, from.mediaId, to.mediaId)) {
            songs.keepForMixOnly(listOf(from.mediaId, to.mediaId))
            drop()
            if (!mayPlan) {
                asked = null
                return false
            }
            leaving = current
            asked = key
            askedAt = analysed()
            lyricsAt = SavedLyrics.stampOf(from.mediaId, to.mediaId)
            job = scope.launch { run(key, current, from, to, duration) }
        }
        if (mixing) return true
        val takeover = transition?.mix?.takeoverSong
        if (!heard && takeover != null && pos > takeover + 1) {
            Logger.w(TAG, "no mix: not ready in time")
            ForkV2Automix.noMix()
            return drop()
        }
        return job?.isActive == true
    }

    /** An analysis or lyrics of the pair have come since it was planned. A mix that is being rendered or played stays as it is. */
    private fun outOfDate(pos: Double, fromId: String, toId: String): Boolean {
        val takeover = transition?.mix?.takeoverSong
        if (takeover != null && pos >= takeover - PREPARE_SEC) return false
        return (missing && analysed() != askedAt) || (job?.isActive == true && SavedLyrics.stampOf(fromId, toId) != lyricsAt)
    }

    /** The next song sounds in the mix, under the outgoing one that is still the one shown. */
    private val nextHeard: Boolean
        get() {
            val mix = rendered?.takeIf { heard } ?: return false
            return (player?.heardSecond ?: 0.0) >= mix.secondOf(transition?.heardAt ?: return false)
        }

    private fun keyOf(current: MpvPlayer, from: GenericMediaItem, to: GenericMediaItem, edits: Int = ForkV2OverrideStore.changes.value) =
        "${from.mediaId}>${to.mediaId}#$edits#${current.songSpeed}#${ForkSongSpeed.key(from.mediaId, to.mediaId)}"

    /** Decodes the playing song and the next one ahead for the overview, or lets go of what is kept for it. */
    fun warm(items: List<GenericMediaItem>) {
        songs.keep(items)
        if (items.isEmpty()) letGoOfEarly()
    }

    /** Makes [plan] from [current]'s song into [to] ready now, to be played after a jump to it. */
    suspend fun prepare(current: MpvPlayer, from: GenericMediaItem, to: GenericMediaItem, plan: ForkV2Transition): Boolean {
        if (heard || mixing) return false
        val key = keyOf(current, from, to)
        val ready = early?.takeIf { it.of == key && it.plan.isAs(plan) } ?: make(key, plan, from, to)
        if (early !== ready) letGoOfEarly()
        early = ready
        return try {
            ready.file.await() != null
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
            false // another mix took its place
        }
    }

    private fun ForkV2Transition.isAs(other: ForkV2Transition) =
        mix.takeoverSong == other.mix.takeoverSong && plan.mixOutTrackTime == other.plan.mixOutTrackTime &&
            plan.mixInTrackTime == other.plan.mixInTrackTime && plan.durationSec == other.plan.durationSec

    private fun letGoOfEarly() {
        val was = early ?: return
        early = null
        if (was !== made) delete(was)
    }

    /** The file of [plan]: the one that is there or on its way, or a new one. */
    private fun make(key: String, plan: ForkV2Transition, from: GenericMediaItem, to: GenericMediaItem): Made {
        listOfNotNull(made, early).firstOrNull { it.of == key && it.plan.isAs(plan) }?.let { return it }
        val file =
            scope.async {
                try {
                    render(plan, from, to)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.w(TAG, "no mix: $e")
                    null
                }
            }
        return Made(key, plan, file)
    }

    private suspend fun run(key: String, current: MpvPlayer, fromItem: GenericMediaItem, toItem: GenericMediaItem, duration: Double) {
        try {
            val saved = ForkV2OverrideStore.get(fromItem.mediaId, toItem.mediaId)
            val ready = early?.takeIf { it.of == key && current.time / 1000.0 < it.plan.mix.takeoverSong - READY_SEC }
            if (ready == null) letGoOfEarly() else ForkV2Automix.tellLater(fromItem.mediaId, saved)
            val plan = ready?.plan ?: plan(key, current, fromItem, toItem, duration, saved) ?: return noMix()
            Logger.i(TAG, "plan $key: $plan")
            if (abs(plan.pace - current.songSpeed) > 1e-4) {
                Logger.w(TAG, "no mix: planned at x${plan.pace}, but the song plays at x${current.songSpeed}")
                return noMix()
            }
            transition = plan
            told = ForkV2Playing.Mix(fromItem.mediaId, toItem.mediaId, plan, saved).also { ForkV2Playing.now = it }
            while (current.time / 1000.0 < plan.mix.takeoverSong - PREPARE_SEC) delay(200)
            val file = ready ?: make(key, plan, fromItem, toItem)
            made = file
            val mix = file.file.await() ?: return noMix()
            rendered = mix
            lead(current, mix, toItem)
            if (mixing) return
        } catch (e: CancellationException) {
            throw e // [drop] has cleaned up
        } catch (e: Exception) {
            Logger.w(TAG, "no mix: $e")
        }
        current.setFadeGain(1.0)
        if (asked == null) stop() else noMix()
    }

    /** This song's mix isn't coming; after [askAgain] another may. */
    private fun noMix() {
        ForkV2Automix.noMix()
        stop()
    }

    private suspend fun plan(
        key: String,
        current: MpvPlayer,
        fromItem: GenericMediaItem,
        toItem: GenericMediaItem,
        duration: Double,
        saved: ForkV2MixOverride?,
    ): ForkV2Transition? {
        missing = true
        val (from, to) = coroutineScope { listOf(fromItem, toItem).map { async { analysis(it.mediaId) } }.awaitAll() }
        missing = from == null || to == null
        val planned =
            withContext(Dispatchers.Default) {
                runCatching { ForkV2Automix.planPlayed(fromItem.mediaId, toItem.mediaId, from, to, duration, current.time / 1000.0, saved) }
            }
        planned.onFailure { Logger.w(TAG, "no plan for $key: $it") }
        return planned.getOrNull()
    }

    /** The user paused or sought: the next [tick] plans anew. */
    private fun askAgain() {
        asked = null
    }

    private suspend fun render(plan: ForkV2Transition, from: GenericMediaItem, to: GenericMediaItem): RenderedMix? {
        temporary.mkdirs()
        songs.keepForMix(listOf(from, to)) // both at once
        val n = number++
        return decoded(from, "mix$n-from.pcm") { a ->
            decoded(to, "mix$n-to.pcm") { b ->
                val file = File(temporary, "mix$n.wav")
                val first = a.at(gain(from.mediaId))
                val second = b.at(gain(to.mediaId))
                val started = System.currentTimeMillis()
                val mix =
                    try {
                        val job = currentCoroutineContext()
                        withContext(Dispatchers.Default) { RenderedMix.render(first, second, plan, file, floats = true) { job.ensureActive() } }
                    } catch (e: Throwable) {
                        file.delete() // also a half one, for want of room
                        throw e
                    }
                if (mix == null) file.delete()
                Logger.i(TAG, "rendered ${mix?.end} s in ${System.currentTimeMillis() - started} ms")
                mix
            }
        }
    }

    /** [use]s [item] as it is decoded ahead, or, when that failed, decodes it into [name] for this once. */
    private suspend fun decoded(item: GenericMediaItem, name: String, use: suspend (PcmFile) -> RenderedMix?): RenderedMix? {
        var used = false
        val mix =
            songs.with(item.mediaId) {
                used = true
                use(it)
            }
        if (used) return mix
        val song = decode(item, File(temporary, name)) ?: return null.also { Logger.w(TAG, "no mix: ${item.mediaId} can't be decoded") }
        return song.use { use(it) }
    }

    /** Plays the mix silently beside the outgoing song, takes over from it, and waits for the incoming song's entry, then for the window's end. */
    private suspend fun lead(current: MpvPlayer, mix: RenderedMix, to: GenericMediaItem) {
        val out = HandleDeck(current)
        fun fileSecond() = out.position - mix.outgoingAtStart
        while (fileSecond() < 0 || current.isPaused) delay(50)
        val seeks = current.seeks.get()
        val from = fileSecond() + HEAD_START_SEC
        val beside = open(mix.file, from) ?: return
        player = beside
        beside.songSpeed = mix.pace.toFloat()
        var reached = 0.0
        val deck =
            object : Deck by HandleDeck(beside) {
                override val position get() = beside.heardSecond.also { if (it > 0) reached = it }
            }
        while (fileSecond() < from) delay(5)
        beside.play()
        val timeLeft = { fileSecond().let { if (it < 0) 0.0 else (mix.takeover - it) / mix.pace - 0.3 } } // none after a seek back
        val off = InStep.bring(deck, ::fileSecond, timeLeft, stretched = mix.pace != 1.0) { Logger.i(TAG, "mix: $it") } ?: return Logger.w(TAG, "no mix: not in step in time")
        val gone = { current.isReleased || current.seeks.get() != seeks }
        if (gone() || current.isPaused) return askAgain()
        told?.second = { beside.heardSecond.takeIf { it > 0 }?.let(mix::mixSecondOf) }
        told?.heard = true
        heard = true // before the first step: [drop] then gives the outgoing song its sound back
        InStep.pass(out, deck, off)
        Logger.i(TAG, "the mix is heard from ${deck.position} s of it")
        if (!InStep.playsOnTo(deck, mix.entry, out, { current.isPaused }, gone, { nextHeard }) { if (it) beside.pause() else beside.play() }) {
            // paused, sought, or the mix's own player failed: the outgoing song's is right again
            Logger.i(TAG, "the mix is given up at $reached s of it")
            if (!current.isReleased && current.seeks.get() == seeks) InStep.catchUp(out, reached + mix.outgoingAtStart, current.length / 1000.0)
            return askAgain()
        }
        lost = reached < mix.entry
        if (lost) Logger.w(TAG, "the mix's player failed at $reached s of it, and its first song is over: on to the next")
        afterwards = null
        early = null // it is played once
        mixing = true
        enter()
        songs.keepForMixOnly(listOf(to.mediaId)) // the next mix is out of it
        val end = transition?.let { mix.secondOf(it.overAt) } ?: return
        while (mixing && !ended && beside.heardSecond < end) delay(SHOWN_MS)
        if (mixing) MixWindow.ends()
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
            if (lost) {
                transition?.let { to.seek(it.incomingCue) }
                passed = true
                return InStep.passOn(from, to)
            }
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
                    return InStep.passOn(from, to)
                }
                to.seek(mix.incomingAt(mix.end))
                if (!ended && InStep.reach(from, mix.end - FADE_SEC) { false }) InStep.passOn(from, to)
                return
            }
            val off = InStep.bring(to, { mix.incomingAt(from.position) }, timeLeft, stretched = mix.pace != 1.0 || incoming.songSpeed != 1f) { Logger.i(TAG, "next song: $it") }
            if (off == null) {
                Logger.w(TAG, "the next song's player didn't get in step")
                incomingSec?.let { if (abs(to.position - it) > LOST_SEC) to.seek(it) }
            }
            passed = true
            InStep.passOn(from, to, off)
            Logger.i(TAG, "handed over at ${to.position} s of the next song")
        } finally {
            if (!passed && !lost && !incoming.isReleased) incomingSec?.let { if (abs(to.position - it) > LOST_SEC) to.seek(it) }
            leaving = null // stays silent: its player is on its way out
            cancel()
        }
    }

    /** No mix is wanted for now: also lets go of the songs decoded for one. */
    fun off() {
        songs.keepForMixOnly(emptyList())
        cancel()
    }

    /** The player is gone. */
    fun release() {
        cancel()
        songs.close()
    }

    /** Ends whatever is planned or playing. The songs decoded for it stay, as the next mix is likely to need one. */
    fun cancel() {
        ForkV2Automix.noMix()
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
        rendered = null
        if (ForkV2Playing.now === told) ForkV2Playing.now = null
        told = null
        made?.takeIf { it !== early }?.let(::delete)
        made = null
        lost = false
        afterwards?.let {
            afterwards = null
            it()
        }
    }

    private fun delete(what: Made) {
        if (!what.file.isCompleted) return what.file.cancel() // it leaves nothing behind
        if (what.file.isCancelled) return
        scope.launch(Dispatchers.IO) {
            val mix = what.file.await() ?: return@launch
            // Windows can't delete it before the player has let go
            repeat(20) {
                mix.close()
                if (!mix.file.exists()) return@launch
                delay(500)
            }
        }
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

        /** How often it is looked whether the mix's window has ended. */
        const val SHOWN_MS = 50L

        /** A mix that is ready is still joined so long before it is heard. */
        const val READY_SEC = 3.0

        /** Before the mix's file ends: the passing on takes 60 ms, and the last bit is never reported. */
        const val FADE_SEC = 0.5
    }
}

private const val LOST_SEC = InStep.LOST_SEC
