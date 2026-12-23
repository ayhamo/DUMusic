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
package com.simpmusic.media_jvm.fork.addons

import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.extension.isVideo
import com.maxrave.logger.Logger
import com.simpmusic.media_jvm.mpv.MpvPlayer
import com.simpmusic.media_jvm.mpv.MpvPlayerEventAdapter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.simpmusic.fork.addonplay.play.AddonPlayer
import org.simpmusic.fork.addonplay.play.Now
import org.simpmusic.fork.addonplay.play.ReadyCopy
import org.simpmusic.fork.addonplay.play.Swap
import org.simpmusic.fork.addonplay.play.Track
import org.simpmusic.fork.addons.Song
import kotlin.math.abs
import kotlin.math.cbrt

/** The PC's player as the addons use it. */
internal class PcAddonPlayer(private val deck: PcDeck, private val copies: PcCopies, private val scope: CoroutineScope) : AddonPlayer {
    private val system = copies.system

    override suspend fun now(): Now? =
        onPlayer {
            val item = deck.item ?: return@onPlayer null
            val player = deck.steady ?: return@onPlayer null
            val length = player.length
            Now(
                track = trackOf(item, length),
                source = player.copy,
                playing = deck.wantsToPlay,
                stalled = player.waitsForData,
                positionSec = player.time / 1000.0,
                durationSec = length / 1000.0,
                nextInSec = deck.msUntilNext() / 1000.0,
            )
        }

    override suspend fun next(): Track? = onPlayer { deck.nextItem?.let { trackOf(it, deck.knownDurationMs(it.mediaId) ?: 0) } }

    override suspend fun reloadNext(videoId: String) = onPlayer { deck.prepareAgain(videoId) }

    override suspend fun reload() = onPlayer { deck.reload() }

    /** True when [player] played a copy that stopped working: YouTube's audio goes on from the same second. */
    fun tookOver(player: MpvPlayer?): Boolean {
        val copy = player?.copy ?: return false
        Logger.w(TAG, "the copy of ${copy.song.id} stopped; back to YouTube")
        system.failed(copy, notDecoded = false)
        deck.reload()
        return true
    }

    /** A copy is taking over, or YouTube's audio from it: no mix may be planned meanwhile. */
    var swapping = false
        private set

    /**
     * A second, silent mpv starts the song from [to] at the same moment, is moved into step with the first one, and then
     * the first fades into it. Nothing is changed when any of that doesn't work out.
     */
    override suspend fun swap(
        videoId: String,
        to: ReadyCopy?,
    ): Swap =
        onPlayer {
            val item = deck.item?.takeIf { it.mediaId == videoId } ?: return@onPlayer Swap.LATER
            val from = deck.steady?.takeIf { !it.isPassedThrough && !it.waitsForData } ?: return@onPlayer Swap.LATER
            if (!deck.wantsToPlay || deck.msUntilNext() < SWAP_MS + 5000) return@onPlayer Swap.LATER
            swapping = true
            var built: MpvPlayer? = null
            var taken = false
            try {
                val url = if (to != null) copies.relay.link(to) else deck.youtubeUrl(item) ?: return@onPlayer Swap.FAILED
                val spare = deck.build(videoId)?.also { built = it } ?: return@onPlayer Swap.FAILED
                to?.let(spare::playCopy)
                val undisturbed = { deck.steady === from && deck.wantsToPlay }
                val result = withTimeoutOrNull(SWAP_MS) { Blend(from, spare, deck.speed, undisturbed).run(url) } ?: Swap.FAILED
                Logger.i(TAG, "${to ?: "YouTube"}: $result")
                if (result == Swap.DONE) {
                    taken = true
                    deck.take(spare)
                }
                result
            } finally {
                swapping = false
                if (!taken) {
                    built?.release()
                    if (deck.isAlone(from)) from.setFadeVolume(100)
                }
            }
        }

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
        val usable = !system.isOwnFile(item.mediaId) && !deck.isOffLimits(item) && !copies.isDownloaded(item.mediaId)
        return Track(song, usable, copies.youtubeKbps(item.mediaId))
    }

    private suspend fun <T> onPlayer(work: suspend () -> T): T = withContext(scope.coroutineContext.minusKey(kotlinx.coroutines.Job)) { work() }

    private companion object {
        const val TAG = "Addons"
        const val SWAP_MS = 25_000L
    }
}

/**
 * Brings [to], silent, into step with [from], which is being heard, and fades over. Both report the moment that leaves
 * the sound device (`audio-pts`), so this holds whatever each one has buffered.
 */
internal class Blend(
    private val from: MpvPlayer,
    private val to: MpvPlayer,
    private val speed: Float,
    private val undisturbed: () -> Boolean,
) {
    suspend fun run(url: String): Swap {
        val opened = CompletableDeferred<Boolean>()
        to.setEventListener(
            object : MpvPlayerEventAdapter() {
                override fun restarted(player: MpvPlayer) {
                    opened.complete(true)
                }

                override fun error(player: MpvPlayer) {
                    opened.complete(false)
                }
            },
        )
        to.setFadeVolume(0)
        val startMs = from.time + LEAD_MS
        to.loadFile(url, startPaused = true, startMs = startMs)
        val asked = System.nanoTime()
        val open = opened.await()
        Logger.i("Addons", "the copy ${if (open) "opened" else "did not open"} after ${(System.nanoTime() - asked) / 1_000_000} ms")
        if (!open) return Swap.FAILED
        while (from.time < startMs - PLAY_EARLY_MS) {
            if (!steady()) return Swap.LATER
            delay(POLL_MS)
        }
        to.play()

        var off: Double
        var tries = 0
        while (true) {
            delay(SETTLE_MS)
            off = offSec() ?: return Swap.LATER
            if (abs(off) < IN_STEP_SEC || tries == MAX_TRIES) break
            tries++
            correct(off)
        }
        Logger.i("Addons", "%.1f ms off after %d corrections".format(off * 1000, tries))
        if (abs(off) > CLOSE_ENOUGH_SEC) return Swap.FAILED

        for (step in 1..FADE_STEPS) {
            if (!steady()) return Swap.LATER
            // mpv cubes its volume; these two make a straight line together.
            val part = step / FADE_STEPS.toDouble()
            to.setFadeVolume(Math.round(100 * cbrt(part)).toInt())
            from.setFadeVolume(Math.round(100 * cbrt(1 - part)).toInt())
            delay(FADE_STEP_MS)
        }
        // The faded sound is still on its way to the speaker.
        delay(OUTPUT_MS)
        // A seek still goes to [from]. While it lasts nothing is heard there, and then it shows as a jump.
        var misses = 0
        while (from.heardSec == null && misses++ < READINGS) delay(POLL_MS)
        return if (from.heardSec != null && steady()) Swap.DONE else Swap.LATER
    }

    private var seen: Pair<Long, Double>? = null

    /** False once the user, or the end of the song, has other plans; a seek shows as a jump. */
    private fun steady(): Boolean {
        val at = from.heardSec ?: return undisturbed()
        val now = System.nanoTime()
        val jumped = seen?.let { (then, was) -> abs((at - was) - (now - then) / 1e9 * speed) > JUMP_SEC } ?: false
        seen = now to at
        return undisturbed() && !jumped
    }

    /** [to] is this much ahead: the median of many readings. */
    private suspend fun offSec(): Double? {
        val readings = ArrayList<Double>()
        var misses = 0
        while (readings.size < READINGS) {
            delay(POLL_MS)
            if (!steady() || misses > READINGS) return null
            val before = from.heardSec
            val t0 = System.nanoTime()
            val there = to.heardSec
            val t1 = System.nanoTime()
            val after = from.heardSec
            val t2 = System.nanoTime()
            if (before == null || there == null || after == null) {
                misses++
                continue
            }
            // [from] at the very moment [to] was asked.
            val share = (t1 - t0).toDouble() / (t2 - t0).coerceAtLeast(1)
            readings += there - (before + (after - before) * share)
        }
        return readings.sorted()[READINGS / 2]
    }

    /** Silent, it may wait, jump or run a little faster. */
    private suspend fun correct(off: Double) {
        when {
            abs(off) <= NUDGE_SEC -> {
                // another speed than 1 needs mpv's pitch correction all the time
                val rate = { x: Float -> if (speed == 1f) to.catchUp(x) else to.setRate(speed / to.songSpeed * x) }
                rate(if (off > 0) 1 - NUDGE else 1 + NUDGE)
                delay((abs(off) / NUDGE / speed * 1000).toLong())
                rate(1f)
            }
            off > 0 -> {
                to.pause()
                delay((off / speed * 1000).toLong())
                to.play()
            }
            else -> to.seekTo(to.time + Math.round(-off * 1000))
        }
    }

    private companion object {
        /** Time for the second player to open the song before the first one gets there. */
        const val LEAD_MS = 2500L
        const val PLAY_EARLY_MS = 100L
        const val POLL_MS = 15L
        const val SETTLE_MS = 700L
        const val READINGS = 25
        const val MAX_TRIES = 6
        const val IN_STEP_SEC = 0.002
        const val CLOSE_ENOUGH_SEC = 0.012
        const val NUDGE_SEC = 0.08
        const val NUDGE = 0.05f
        const val JUMP_SEC = 0.5
        const val FADE_STEPS = 12
        const val FADE_STEP_MS = 10L
        const val OUTPUT_MS = 400L
    }
}
