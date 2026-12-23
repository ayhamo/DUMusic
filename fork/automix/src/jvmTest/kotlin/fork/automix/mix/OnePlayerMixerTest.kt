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
package fork.automix.mix

import fork.automix.plan.ForkSongSpeed
import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2OverrideStore
import fork.automix.plan.ForkV2Transition
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The proof that a mix is sample-accurate without a phone: two click songs through the plan and the mixer, measured. */
class OnePlayerMixerTest {

    private class Run(val out: FloatArray, val mixer: OnePlayerMixer, val incoming: IncomingSong, val plan: ForkV2Transition)

    private fun decoded(b: ClickSong, rate: Int, mixerOf: (IncomingSong) -> OnePlayerMixer): Pair<IncomingSong, OnePlayerMixer> {
        val song = IncomingSong(rate, 90.0)
        val mixer = mixerOf(song)
        val from = (mixer.incomingFrom * b.rate).toInt()
        song.begin(from.toDouble() / b.rate, b.rate)
        var at = from
        while (at < b.frames && song.decodedTo < mixer.incomingUntil) {
            val n = minOf(1152, b.frames - at)
            song.push(b.stereo.copyOfRange(at * 2, (at + n) * 2), n)
            at += n
        }
        if (at >= b.frames) song.finish()
        assertTrue(mixer.ready, "decoded to ${song.decodedTo}, wanted ${mixer.incomingUntil}")
        return song to mixer
    }

    /** The whole of A up to and through its mix into B, [sec] seconds past the earliest hand-over. */
    private fun run(a: ClickSong, b: ClickSong, ov: ForkV2MixOverride? = null, sec: Double = 3.0): Run {
        val plan = ForkV2Automix.planBlend("a", "b", a.analysis("a"), b.analysis("b"), a.seconds, 30.0, ov)
        val (song, mixer) = decoded(b, a.rate) { OnePlayerMixer(plan, a.rate, it) }
        val end = mixer.settledFrame + (sec * a.rate).toLong()
        val out = FloatArray((end.toInt() + mixer.blockFrames) * 2)
        a.stereo.copyInto(out, 0, 0, mixer.startFrame.toInt() * 2)
        var fed = mixer.listenFrame
        val block = FloatArray(mixer.blockFrames * 2)
        while (mixer.position < end) {
            while (mixer.wantsOutgoing()) {
                val n = minOf(777, a.frames - fed.toInt())
                if (n <= 0) mixer.endOutgoing() else mixer.listen(fed, a.stereo, fed.toInt(), n)
                fed += n
            }
            val at = mixer.position.toInt()
            mixer.render(block)
            block.copyInto(out, at * 2)
        }
        return Run(out, mixer, song, plan)
    }

    private fun beats(name: String, a: ClickSong, b: ClickSong): Double {
        val r = run(a, b)
        val m = r.plan.mix
        val origin = m.takeoverSong
        val off = ArrayList<Double>()
        for (k in 0 until 400) {
            // where the plan puts A's beat on the mix clock
            val t = (0..4000).map { m.t0 + m.D * it / 4000 }.firstOrNull { m.out.unwrappedAt(it) >= a.beatAt(k) } ?: continue
            if (t < m.t0 + 0.5 || t > m.t0 + m.D - 0.5) continue
            val x = clickAt(r.out, 0, a.rate, origin + t) ?: continue
            val y = clickAt(r.out, 1, a.rate, origin + t) ?: continue
            off += (y - x) * 1000
        }
        val mean = off.average()
        val sd = sqrt(off.sumOf { (it - mean) * (it - mean) } / off.size)
        val worst = off.maxOf { abs(it) }
        println("BEATS $name: ${off.size} beats, B-A mean %+.2f ms, sd %.2f, worst %.2f (x%.4f, ${r.plan.plan.bars} bars, ${r.plan.plan.style})".format(mean, sd, worst, r.plan.plan.outRate))
        assertTrue(off.size >= 12, "only ${off.size} beats heard on both sides")
        return worst
    }

    @Test
    fun theBeatsOfBothSongsFallTogether() {
        val worst = listOf(
            beats("120@96k > 124@44.1k", ClickSong(120.0, 96_000, 0, 0.21), ClickSong(124.0, 44_100, 1, 0.37)),
            beats("120@44.1k > 124@48k", ClickSong(120.0, 44_100, 0, 0.21), ClickSong(124.0, 48_000, 1, 0.37)),
            beats("128@48k > 125@48k", ClickSong(128.0, 48_000, 0, 0.21), ClickSong(125.0, 48_000, 1, 0.37)),
            beats("120@48k > 120@48k", ClickSong(120.0, 48_000, 0, 0.21), ClickSong(120.0, 48_000, 1, 0.37)),
        )
        assertTrue(worst.max() < 10.0, "worst beat distances $worst ms")
    }

    /** Songs at their playlist speeds: the mix is laid out in the outgoing song's time, its player then runs at that song's speed. */
    @Test
    fun songsAtTheirPlaylistSpeedsStayInStep() {
        for ((o, i) in listOf(1.03228 to 1.0, 1.0 to 1.03333, 0.97057 to 1.03228, 1.08 to 1.08)) {
            val a = ClickSong(120.0, 48_000, 0, 0.21)
            val b = ClickSong(Math.round(120.0 * o / i * 1.01 * 10) / 10.0, 48_000, 1, 0.37)
            val r = atSpeeds(o, i) { run(a, b, it, 6.0) }
            val m = r.plan.mix
            assertEquals("blend", r.plan.plan.style)
            assertEquals(o, r.mixer.pace, 1e-9)
            assertEquals(o, r.plan.plan.speedOut, 1e-9)
            // the outgoing song itself up to the blend, though it plays at another speed
            val same = (r.mixer.startFrame.toInt() * 2 until ((m.takeoverSong + 3.9 * o) * a.rate).toInt() * 2).maxOf { abs(r.out[it] - a.stereo[it]) }
            assertTrue(same < 1e-5, "x$o: the outgoing song differs by $same")
            // the beats fall together
            var beats = 0
            for (k in 0 until 400) {
                val t = (0..4000).map { m.t0 + m.D * it / 4000 }.firstOrNull { m.out.unwrappedAt(it) >= a.beatAt(k) } ?: continue
                if (t < m.t0 + 0.5 || t > m.t0 + m.D - 0.5) continue
                val x = clickAt(r.out, 0, a.rate, m.takeoverSong + t * o) ?: continue
                val y = clickAt(r.out, 1, a.rate, m.takeoverSong + t * o) ?: continue
                assertTrue(abs(y - x) < 0.010, "x$o > x$i: beat $k is ${(y - x) * 1000} ms off")
                beats++
            }
            assertTrue(beats >= 12, "only $beats beats heard on both sides")
            // settled, the incoming song goes on at its own speed over the outgoing one's, and is where the mixer says
            val from = r.mixer.settledFrame
            val song = { at: Long -> r.mixer.incomingAt(at)!! / a.rate }
            assertEquals(i / o, song(from + a.rate) - song(from), 1e-9)
            assertEquals(m.`in`.unwrappedAt((from.toDouble() / a.rate - m.takeoverSong) / o), song(from), 0.0055)
            var heard = 0
            for (k in 0 until 400) {
                val at = from + ((b.beatAt(k) - song(from)) * o / i * a.rate).toLong()
                if (at < from + a.rate / 2 || at > r.mixer.position - a.rate / 2) continue
                val y = clickAt(r.out, 1, a.rate, at.toDouble() / a.rate) ?: continue
                assertEquals(at.toDouble() / a.rate, y, 0.0075, "x$o > x$i: the next song's beat $k")
                heard++
            }
            assertTrue(heard >= 6, "only $heard beats of the next song alone")
        }
    }

    private fun <T> atSpeeds(o: Double, i: Double, block: (ForkV2MixOverride) -> T): T {
        val ov = ForkV2MixOverride().apply { speedOut = o; speedIn = i }
        ForkV2OverrideStore.put("a", "b", ov)
        ForkSongSpeed.on = true
        try {
            ForkSongSpeed.playing(null, "a", "b", null)
            return block(ov)
        } finally {
            ForkSongSpeed.on = false
            ForkV2OverrideStore.clear()
        }
    }

    @Test
    fun theTakeoverIsTheSongItselfAndTheHandOverTheNextSongItself() {
        val a = ClickSong(120.0, 96_000, 0, 0.21)
        val b = ClickSong(124.0, 44_100, 1, 0.37)
        val r = run(a, b)
        val m = r.plan.mix
        // up to the speed-up the mixer plays the outgoing song sample for sample
        val rampAt = ((m.takeoverSong + 3.9) * a.rate).toInt()
        val takeover = (r.mixer.startFrame.toInt() * 2 until rampAt * 2).maxOf { abs(r.out[it] - a.stereo[it]) }
        // from the settled frame on, the incoming song sample for sample, at a fixed distance
        val shift = r.mixer.incomingShift!!
        val pcm = r.incoming.pcm
        val from = r.mixer.settledFrame
        val till = r.mixer.position
        val handOver = (from until till).maxOf { maxOf(abs(r.out[2 * it.toInt()] - pcm.left(it + shift)), abs(r.out[2 * it.toInt() + 1] - pcm.right(it + shift))) }
        // and that is where the plan wants it
        val planned = m.`in`.unwrappedAt((till / a.rate.toDouble()) - m.takeoverSong)
        val offPlan = ((till + shift).toDouble() / a.rate - planned) * 1000
        println("TAKEOVER worst sample difference %.2e, HAND-OVER %.2e, incoming song %+.2f ms off its plan".format(takeover, handOver, offPlan))
        assertTrue(takeover < 1e-5)
        assertTrue(handOver < 1e-5)
        assertTrue(abs(offPlan) <= 5.1)
    }

    @Test
    fun theFadeAndTheNextPlayersFadeAddUpToTheSong() {
        val a = ClickSong(120.0, 48_000, 0, 0.21)
        val b = ClickSong(124.0, 48_000, 1, 0.37)
        val plan = ForkV2Automix.planShown("a", "b", a.analysis("a"), b.analysis("b"), a.seconds, 30.0)
        val (song, mixer) = decoded(b, a.rate) { OnePlayerMixer(plan, a.rate, it) }
        mixer.endOutgoing()
        val block = FloatArray(mixer.blockFrames * 2)
        while (mixer.position <= mixer.settledFrame) mixer.render(block)
        val at = mixer.position + 1000
        val shift = mixer.incomingShift!!
        mixer.handOver(at)
        while (!mixer.finished) {
            val from = mixer.position
            mixer.render(block)
            for (f in 0 until mixer.blockFrames) {
                val own = ((from + f - at).toFloat() / mixer.fadeFrames).coerceIn(0f, 1f) * song.pcm.left(from + f + shift)
                assertEquals(song.pcm.left(from + f + shift), block[2 * f] + own, 1e-5f)
            }
        }
    }

    @Test
    fun everyPresetPlaysCleanAndNeverFallsSilent() {
        val a = ClickSong(120.0, 48_000, 0, 0.21)
        val b = ClickSong(124.0, 44_100, 1, 0.37)
        val far = ClickSong(97.0, 44_100, 1, 0.37)
        val asked = ForkV2MixOverride.PRESETS.filter { it != "none" }.map { it to ForkV2MixOverride.fromJson(mapOf("v" to 1.0, "preset" to it)) } + ("auto" to null)
        for ((name, ov) in asked) for (next in listOf(b, far)) {
            val r = run(a, next, ov, 1.0)
            val peak = r.out.maxOf { if (it.isFinite()) abs(it) else 9f }
            assertTrue(peak <= 1f, "$name peaks at $peak")
            // 0.2 s windows from the takeover to the end: a song is always heard
            val step = a.rate / 5
            for (w in r.mixer.startFrame.toInt() until r.mixer.settledFrame.toInt() step step) {
                val rms = sqrt((w * 2 until (w + step) * 2).sumOf { r.out[it].toDouble() * r.out[it] } / (step * 2))
                assertTrue(rms > 1e-4, "$name into ${next.bpm.roundToInt()}: silent at ${w / a.rate.toDouble() - r.plan.mix.takeoverSong} s of the mix (${r.plan.plan})")
            }
        }
    }

    @Test
    fun aSongConvertedToAnotherRateStaysInTime() {
        val b = ClickSong(124.0, 44_100, 1, 0.37, bars = 40)
        for (rate in listOf(48_000, 96_000, 32_000)) {
            val song = IncomingSong(rate, 90.0)
            song.begin(0.0, b.rate)
            var at = 0
            while (at < b.frames) {
                val n = minOf(1000, b.frames - at)
                song.push(b.stereo.copyOfRange(at * 2, (at + n) * 2), n)
                at += n
            }
            song.finish()
            val out = FloatArray(song.pcm.end.toInt() * 2) { if (it % 2 == 0) song.pcm.left(it / 2L) else song.pcm.right(it / 2L) }
            val worst = (4 until 156).maxOf { k -> abs(clickAt(out, 1, rate, b.beatAt(k))!! - clickAt(b.stereo, 1, b.rate, b.beatAt(k))!!) * 1000 }
            println("RESAMPLE 44100 > $rate: worst click ${"%.3f".format(worst)} ms off")
            assertTrue(worst < 0.2)
        }
    }
}
