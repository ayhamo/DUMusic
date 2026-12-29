/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.mix

import fork.automix.plan.ForkSongSpeed
import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2Curves
import fork.automix.plan.ForkV2Mix
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2OverrideStore
import fork.automix.plan.ForkV2Planner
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
    private fun run(a: ClickSong, b: ClickSong, ov: ForkV2MixOverride? = null, sec: Double = 3.0, plan: ForkV2Transition = ForkV2Automix.planBlend("a", "b", a.analysis("a"), b.analysis("b"), a.seconds, 30.0, ov)): Run {
        val others = SongParts(plan).others.map { part ->
            val from = if (part.outgoing) a else b
            DecodedPart(part, IncomingSong(a.rate, part.seconds)).also {
                val first = (part.from * from.rate).toInt()
                val last = minOf(from.frames, first + ((part.seconds - 1) * from.rate).toInt())
                it.song.begin(first.toDouble() / from.rate, from.rate)
                it.song.push(from.stereo.copyOfRange(first * 2, last * 2), last - first)
            }
        }
        val (song, mixer) = decoded(b, a.rate) { OnePlayerMixer(plan, a.rate, it, others) }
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

    /** The returns take some 4 MB and the hall some time to make, on the audio thread. */
    @Test
    fun aMixWithoutEffectsNeverSetsThemUp() {
        val a = ClickSong(120.0, 48_000, 0, 0.21)
        val b = ClickSong(124.0, 48_000, 1, 0.37)
        val made = ForkV2Automix.planBlend("a", "b", a.analysis("a"), b.analysis("b"), a.seconds, 30.0, null)
        for (deck in listOf(made.mix.out, made.mix.`in`)) for (lane in listOf(deck.echoSend, deck.reverbSend, deck.delaySend, deck.noise)) lane.pts.clear()
        val r = run(a, b, plan = ForkV2Transition(made.plan, made.mix))
        assertEquals(false, r.plan.effects)
        assertTrue(r.out.any { it != 0f })
        fun Any.field(name: String): Any? = javaClass.getDeclaredField(name).also { it.isAccessible = true }.get(this)
        assertEquals(0, r.mixer.field("fx")!!.field("channels"))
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

    /** The mix of [p], set by hand, played on click songs. */
    private fun play(p: ForkV2Planner.Plan, a: ClickSong, b: ClickSong) = run(a, b, plan = ForkV2Transition(p, ForkV2Mix.blend(p, "a", "b", a.seconds)))

    private fun blendOf(a: ClickSong, b: ClickSong, inBeat: Int) = ForkV2Planner.Plan().apply {
        style = "blend"
        v2 = true
        bars = 4
        beatSec = a.beat
        barSec = 4 * a.beat
        durationSec = 16 * a.beat
        mixOutTrackTime = a.beatAt(40)
        mixInTrackTime = b.beatAt(inBeat)
        rate = b.beat / a.beat
        outRate = 1.0
        curves = ForkV2Curves().also { c ->
            c.durationSec = durationSec
            c.out["gain"] = arrayOf(doubleArrayOf(0.0, 1.0), doubleArrayOf(durationSec, 1.0))
            c.`in`["gain"] = arrayOf(doubleArrayOf(0.0, 1.0), doubleArrayOf(durationSec, 1.0))
        }
        preset = "custom"
    }

    /**
     * The mix [change] makes of two loud songs with a hit on the same beats, against the same mix played ten times
     * quieter, which is not limited. The songs' other side is steady, so the two tell the limiter's gain on every frame.
     */
    private fun turnsDownWithoutAClick(change: ForkV2Planner.Plan.() -> Unit = {}) {
        fun mixed(level: Float): Run {
            val a = ClickSong(120.0, 44_100, 0, 0.21)
            val b = ClickSong(120.0, 44_100, 1, 0.37)
            for (song in listOf(a, b)) {
                for (f in 0 until song.frames) {
                    song.stereo[2 * f] = 0f
                    song.stereo[2 * f + 1] = 0.2f * level
                }
                for (k in 0 until 280) {
                    val at = (song.beatAt(k) * song.rate).roundToInt()
                    for (i in 0 until 1323) {
                        val t = i.toDouble() / song.rate
                        song.stereo[2 * (at + i)] = (0.6 * level * kotlin.math.cos(2 * kotlin.math.PI * 1000 * t) * kotlin.math.exp(-t / 0.01)).toFloat()
                    }
                }
            }
            return play(blendOf(a, b, 64).apply(change), a, b)
        }
        val loud = mixed(1.4f) // either song alone stays under the ceiling
        val quiet = mixed(0.14f)
        val mix = loud.plan.mix
        val from = ((mix.takeoverSong + mix.t0) * 44_100).toInt()
        var gain = 1.0
        var steepest = 0.0
        var lowest = 1.0
        // from before the blend's first sample: the gain may have to be down on it
        for (f in from - 2 * loud.mixer.blockFrames until from + (mix.D * 44_100).toInt()) {
            assertTrue(abs(loud.out[2 * f]) <= 0.8913f && abs(loud.out[2 * f + 1]) <= 0.8913f, "over the ceiling at ${f - from}")
            assertTrue(quiet.out[2 * f + 1] > 0.001f, "nothing to tell the gain by at ${f - from}")
            val now = loud.out[2 * f + 1] / (10.0 * quiet.out[2 * f + 1])
            steepest = maxOf(steepest, gain - now)
            lowest = minOf(lowest, now)
            gain = now
        }
        assertTrue(lowest < 0.8, "the limiter had too little to do: $lowest")
        assertTrue(steepest < 0.005, "falls by $steepest in one sample")
    }

    @Test
    fun twoLoudSongsAreTurnedDownWithoutAClick() = turnsDownWithoutAClick()

    /** An echo out's catch: for 10 ms the cut song, its last beat again and the next song sound at once. */
    @Test
    fun aLoudEchosCatchIsTurnedDownWithoutAClick() =
        turnsDownWithoutAClick {
            shape = "echo"
            echo = ForkV2Planner.Echo(4.0, beatSec, 0.53, 0.01)
        }

    /** Two steady tones, one a side: the level of either is read off its side. */
    private fun tones(): Pair<ClickSong, ClickSong> {
        val a = ClickSong(120.0, 48_000, 0, 0.21)
        val b = ClickSong(97.0, 48_000, 1, 0.37)
        for ((side, song) in listOf(a, b).withIndex()) for (f in 0 until song.frames) {
            song.stereo[2 * f] = 0f
            song.stereo[2 * f + 1] = 0f
            song.stereo[2 * f + side] = (0.3 * kotlin.math.sin(2 * kotlin.math.PI * 1000 * f / 48_000)).toFloat()
        }
        return a to b
    }

    private fun peak(r: Run, side: Int, from: Double, to: Double) =
        ((from * 48_000).toInt() until (to * 48_000).toInt()).maxOf { abs(r.out[2 * it + side]) }

    /** A change as radio does it is heard as planned, however short: at full level after 10 ms, the old song fading under it. */
    @Test
    fun aRadioChangeStartsTheNextSongAtFullLevel() {
        for (length in listOf(0.6, 3.0)) {
            val (a, b) = tones()
            val p = ForkV2Planner.Plan().apply {
                style = "crossfade"
                handoff = true
                segue = true
                mixOutTrackTime = a.seconds - 0.1 - length // as late as it is ever planned
                durationSec = length
                mixInTrackTime = 5.0
            }
            val r = play(p, a, b)
            val at = p.mixOutTrackTime
            assertEquals(0f, peak(r, 1, at - 1, at - 0.005), "the next song before the change")
            assertTrue(peak(r, 1, at + 0.015, at + 0.03) > 0.297f, "$length s: ${peak(r, 1, at + 0.015, at + 0.03)} after 15 ms")
            assertTrue(peak(r, 1, at + length / 2, at + length / 2 + 0.01) > 0.297f)
            assertEquals(0.3f * 0.707f, peak(r, 0, at + length / 2, at + length / 2 + 0.002), 0.01f)
            assertTrue(peak(r, 0, at + length + 0.01, at + length + 0.5) < 0.001f, "the old song is gone")
        }
        val (a, b) = tones()
        val plain = play(ForkV2Planner.Plan().apply { style = "crossfade"; mixOutTrackTime = 60.0; durationSec = 3.0; mixInTrackTime = 5.0 }, a, b)
        assertTrue(peak(plain, 1, 60.015, 60.03) < 0.02f, "any other crossfade still rises")
    }

    /** An echo out in the next song's beat: that song whole on the catch, the first repeat with it, the next ones on its beats. */
    @Test
    fun anEchoIsHeardInTheNextSongsBeat() {
        val (a, b) = tones()
        val catch = a.beatAt(80)
        // the beat before the last is a hit and silence, the rest is silent
        for (f in ((catch - 2) * 48_000).toInt() until a.frames) a.stereo[2 * f] = 0f
        val hit = ((catch - 2 * a.beat) * 48_000).roundToInt()
        for (i in 0 until 2400) a.stereo[2 * (hit + i)] = (0.5 * kotlin.math.sin(2 * kotlin.math.PI * 1000 * i / 48_000)).toFloat()
        val p = blendOf(a, b, 8).apply {
            preset = null
            curves = null
            shape = "echo"
            rate = 1.0
            bars = 2
            durationSec = 8 * a.beat
            mixOutTrackTime = catch
            echo = ForkV2Planner.Echo(durationSec / b.beat, b.beat, 0.53, 0.01, fromSec = 2 * a.beat, feedSec = a.beat, onNext = true)
        }
        val r = play(p, a, b)
        for (k in 0..4) {
            val at = catch + k * b.beat
            val want = 0.5f * Math.pow(0.53, k.toDouble()).toFloat()
            assertEquals(want, peak(r, 0, at + 0.02, at + 0.045), 0.06f * want + 0.001f, "repeat $k")
            assertTrue(peak(r, 0, at + 0.06, at + b.beat - 0.01) < 0.02f * want, "silence after repeat $k")
        }
        assertTrue(peak(r, 1, catch + 0.015, catch + 0.03) > 0.295f, "the next song: ${peak(r, 1, catch + 0.015, catch + 0.03)}")
    }

    @Test
    fun aRolledBeatStartsOnEveryRepeatAndCleanly() {
        val a = ClickSong(120.0, 48_000, 0, 0.21)
        val b = ClickSong(124.0, 44_100, 1, 0.37)
        val p = blendOf(a, b, 4)
        val from = a.beatAt(47)
        p.cuesOut = arrayOf(doubleArrayOf(4.0, from, 0.5), doubleArrayOf(6.0, from, 0.25), doubleArrayOf(7.0, from, 0.125))
        val r = play(p, a, b)
        val start = r.plan.mix.takeoverSong + r.plan.mix.t0
        for (at in listOf(3.5, 4.0, 4.5, 5.0, 5.5, 6.0, 6.25, 6.5, 6.75, 7.0, 7.125, 7.25, 7.375, 7.5, 7.625, 7.75)) {
            // sample for sample the song's own beat, from its first moment
            val x = ((start + at) * a.rate).roundToInt()
            val y = (from * a.rate).roundToInt()
            val before = clickAt(r.out, 0, a.rate, start + at)
            assertTrue(before != null && abs(before - start - at) < 0.001, "the repeat at $at is heard at ${before?.minus(start)}")
            assertTrue((-1..1).any { d -> (0 until a.rate / 20).all { abs(a.stereo[2 * (y + it + d)]) < 1e-3f || r.out[2 * (x + it)] != 0f } }, "a hole at $at")
        }
    }

    @Test
    fun aCueMovesTheNextSongOnTheBeatAndItGoesOnFromThere() {
        val a = ClickSong(120.0, 48_000, 0, 0.21)
        val b = ClickSong(124.0, 44_100, 1, 0.37)
        val p = blendOf(a, b, 4)
        // from beat 16 of B to its beat 56
        p.cuesIn = arrayOf(doubleArrayOf(6.0, b.beatAt(56)))
        val r = play(p, a, b)
        val m = r.plan.mix
        val start = m.takeoverSong + m.t0
        for (k in 1..14) {
            val at = start + k * a.beat
            val y = clickAt(r.out, 1, a.rate, at)
            assertTrue(y != null && abs(y - at) < 0.0075, "the next song's beat $k: $y, not $at")
        }
        val settled = r.mixer.settledFrame + a.rate
        val planned = b.beatAt(56) + m.`in`.unwrappedAt(settled.toDouble() / a.rate - m.takeoverSong) - m.`in`.unwrappedAt(m.t0 + 6)
        assertEquals(planned, r.mixer.incomingAt(settled)!! / a.rate, 0.0055)
    }

    /** From a jump on, the next song plays at the jump's speed: its beats are as far apart as that says. */
    @Test
    fun aJumpsSpeedIsHeardAndTheSongGoesOnFromIt() {
        val a = ClickSong(120.0, 48_000, 0, 0.21)
        val b = ClickSong(124.0, 44_100, 1, 0.37)
        val p = blendOf(a, b, 4)
        val speed = 1.0566
        p.cuesIn = arrayOf(doubleArrayOf(4.0, b.beatAt(56), 0.0, speed))
        val r = play(p, a, b)
        val m = r.plan.mix
        val start = m.takeoverSong + m.t0
        for (k in 1..6) {
            val at = start + 4 + k * b.beat / speed
            if (at > start + m.D - 0.1) break
            val y = clickAt(r.out, 1, a.rate, at)
            assertTrue(y != null && abs(y - at) < 0.0075, "beat $k after the jump: $y, not $at")
        }
        val settled = r.mixer.settledFrame + a.rate
        val planned = b.beatAt(56) + m.`in`.unwrappedAt(settled.toDouble() / a.rate - m.takeoverSong) - m.`in`.unwrappedAt(m.t0 + 4)
        assertEquals(planned, r.mixer.incomingAt(settled)!! / a.rate, 0.0055)
    }

    /** Far back and on in both songs, as in a DJ's mix from a file: neither player has those places at hand. */
    @Test
    fun jumpsAnywhereInBothSongsPlayOnTheBeat() {
        val a = ClickSong(120.0, 48_000, 0, 0.21)
        val b = ClickSong(124.0, 44_100, 1, 0.37)
        val p = blendOf(a, b, 100)
        p.cuesOut = arrayOf(doubleArrayOf(2.0, a.beatAt(8), 1.0), doubleArrayOf(5.0, a.beatAt(60)))
        p.cuesIn = arrayOf(doubleArrayOf(4.0, b.beatAt(12)))
        val r = play(p, a, b)
        val parts = SongParts(r.plan)
        assertEquals(listOf(false, true, true), parts.others.map { it.outgoing })
        val start = r.plan.mix.takeoverSong + r.plan.mix.t0
        for (k in 1..14) {
            val at = start + k * a.beat
            for (side in 0..1) {
                val y = clickAt(r.out, side, a.rate, at)
                assertTrue(y != null && abs(y - at) < 0.0075, "beat $k of song $side: $y, not $at")
            }
        }
        val settled = r.mixer.settledFrame + a.rate
        val planned = b.beatAt(12) + r.plan.mix.`in`.unwrappedAt(settled.toDouble() / a.rate - r.plan.mix.takeoverSong) - r.plan.mix.`in`.unwrappedAt(r.plan.mix.t0 + 4)
        assertEquals(planned, r.mixer.incomingAt(settled)!! / a.rate, 0.0055)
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
