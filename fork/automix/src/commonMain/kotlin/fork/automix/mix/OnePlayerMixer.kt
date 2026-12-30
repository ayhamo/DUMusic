/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.mix

import fork.automix.dsp.ForkMixFx
import fork.automix.dsp.ForkMixLimiter
import fork.automix.dsp.ForkMixShelf
import fork.automix.plan.ForkV2Transition
import kotlin.concurrent.Volatile
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * One planned transition rendered as a single stream inside the outgoing song's player: both songs come off one frame
 * counter, so their beats can't drift however the player, its buffer or the phone behave.
 *
 * The counter is the outgoing song's own frame number, carried on past the point where the mix took over: frame
 * [startFrame] is where [render]'s first block replaces the song, and there the song still plays at its own speed, so
 * the block holds the very samples it replaces. The blend follows; from [settledFrame] on, the incoming song plays
 * sample by sample at its own speed, and [handOver] fades it out where its own player takes over.
 *
 * An outgoing song at its playlist speed ([ForkV2Transition.pace]) is slowed or sped up by its player, after this. The
 * whole mix is therefore laid out in that song's own time: the song passes through untouched here too, and the incoming
 * one is rendered at its speed over the outgoing one's.
 *
 * [incoming] holds [SongParts.incoming].
 *
 * [listen], [wantsOutgoing], [endOutgoing] and [render] belong to the audio thread.
 */
class OnePlayerMixer(
    val transition: ForkV2Transition,
    val rate: Int,
    private val incoming: IncomingSong,
    /** The other places its cue jumps go to ([SongParts.others]). */
    private val others: List<DecodedPart> = emptyList(),
) {
    private val mix = transition.mix

    /** The outgoing song's frame at mix second 0. */
    private val origin = (mix.takeoverSong * rate).roundToLong()

    /** The speed the player runs at after this, and the frames of a mix second before it. */
    val pace = transition.pace
    private val perSec = rate * pace

    /** Frames of the incoming song per frame of this counter once it has settled. */
    private val incomingStep = transition.incomingPace / pace

    private fun with(pcm: PcmWindow, out: Boolean): SongPcm {
        val more = others.filter { it.part.outgoing == out }.map { it.song.pcm }
        return if (more.isEmpty()) pcm else JoinedPcm(listOf(pcm) + more)
    }

    private fun clock(mixSec: Double) = origin + (mixSec * perSec).roundToLong()

    val startFrame = clock(START_SEC)

    /** From here the outgoing song is needed ([listen]): the tempo match looks back a little. */
    val listenFrame = startFrame - rate / 5

    /** The moment to call the incoming song the playing one: where it is first heard, in a loop mix later. */
    val entryFrame = clock(transition.enterAt)

    /** Where the incoming song is first heard. */
    val heardFrame = clock(transition.heardAt)

    private val blendStart = clock(mix.t0)
    private val blendEnd = clock(mix.t0 + mix.D)
    private val outgoingEnd = clock(mix.out.stopAt)

    val settledFrame = clock(mix.`in`.knotT.last() + 0.1)

    private val outgoing = PcmWindow(((SongParts.KEPT_SEC + 0.5 + mix.out.loopB - mix.out.loopA + (mix.out.jumps.maxOfOrNull { it.loop } ?: 0.0)) * rate).toInt())
    @Volatile
    private var listening = false
    private var outgoingOver = false
    private val outDeck = TempoDeck(with(outgoing, true), mix.out, rate, pace, jumpsHeld = others.any { it.part.outgoing })
    private val inDeck = TempoDeck(with(incoming.pcm, false), mix.`in`, rate, pace)
    private val outShelf = ForkMixShelf()
    private val inShelf = ForkMixShelf()
    private val fx = ForkMixFx()
    private val limiter = ForkMixLimiter()
    private val frame = ForkV2Transition.Frame()
    private val late = mix.`in`.startAt > mix.t0

    /** Frames in a [render] block: about 20 ms. */
    val blockFrames = max(1, rate / 50 / CONTROL) * CONTROL

    private val a = FloatArray(CONTROL * 2)
    private val b = FloatArray(CONTROL * 2)
    private var gainOut = 1f
    private var gainIn = 0f
    private var noiseOut = 0f
    private var noiseIn = 0f

    /** The block [render] writes, and after it the one made ahead: the limiter must see a peak before it comes. */
    private val blocks = FloatArray(blockFrames * 2 * 2)
    private val coming = FloatArray(blockFrames * 2)
    private var made = startFrame

    /** Whether two sounds add up in the block [render] writes, and in the one after it. */
    private var sums = false
    private var sumsNext = false

    /** The next frame [render] writes. */
    @Volatile
    var position = startFrame
        private set

    private class Settled(val frame: Long, val song: Double)

    @Volatile
    private var settled: Settled? = null

    /** The incoming song's frame playing at frame [at] of this counter, past [settledFrame]; null before. */
    fun incomingAt(at: Long): Double? = settled?.let { it.song + (at - it.frame) * incomingStep }

    /** What [incomingAt] adds to a frame when both songs play at the same speed; null before [settledFrame]. */
    val incomingShift: Long? get() = settled?.takeIf { incomingStep == 1.0 }?.let { it.song.toLong() - it.frame }

    @Volatile
    private var fadeFrom = Long.MAX_VALUE

    /** The last frame that still plays the incoming song from what was decoded. */
    val lastFrame: Long get() = settled?.let { it.frame + ((incoming.pcm.end - it.song) / incomingStep).toLong() } ?: Long.MAX_VALUE

    /** Whether the hand-over's fade is done: only silence (and an effect's tail) is left. */
    val finished: Boolean get() = position >= fadeFrom && position - fadeFrom >= fadeFrames

    val fadeFrames = (FADE_SEC * rate).toInt()

    init {
        inShelf.snap(0f, 0f)
        transition.fxTime?.let { fx.times(it[0] * pace, it[1] * pace) }
        if (transition.echo != null) outShelf.echoRecord(rate)
        if (late) inShelf.lateHold()
    }

    private val incomingPart = SongParts(transition).incoming

    /** The incoming song must be decoded from here to there before the mix may start. */
    val incomingFrom: Double get() = incomingPart.from
    val incomingUntil: Double get() = incomingPart.to

    /** Whether the whole mix can be played from what is decoded. */
    val ready: Boolean get() = (incoming.decodedTo >= incomingUntil || (incoming.complete && incoming.decodedTo >= transition.incomingLast)) && others.all { it.ready }

    /** Whether it has heard nothing yet, and can still be played from the start. */
    val fresh: Boolean get() = !listening

    /** The outgoing song's own [frames] stereo frames from its frame [at]; they must follow each other. */
    fun listen(at: Long, samples: FloatArray, from: Int, frames: Int) {
        if (!listening) {
            listening = true
            outgoing.startAt(at)
        }
        outgoing.write(samples, from, frames)
    }

    /** Whether [render] needs more of the outgoing song first. */
    fun wantsOutgoing(): Boolean =
        !outgoingOver && made < outgoingEnd && outgoing.end < outDeck.needs(position - origin + 2 * blockFrames)

    /** The outgoing song has no more samples: what is missing is silence. */
    fun endOutgoing() {
        outgoingOver = true
    }

    /** From frame [at] the incoming song fades out over [fadeFrames]: its own player fades in on the same samples. */
    fun handOver(at: Long) {
        fadeFrom = at
    }

    /** The next [blockFrames] stereo frames into [out]. */
    fun render(out: FloatArray) {
        val size = blockFrames * 2
        while (made < position + 2 * blockFrames) {
            blocks.copyInto(blocks, 0, size, 2 * size)
            sums = sumsNext
            make()
        }
        // the block before a sum counts as well: the gain falls before the peak, so up to a block of one song alone is limited
        val active =
            when {
                sumsNext -> 2 * blockFrames
                sums -> blockFrames
                else -> 0
            }
        limiter.process(blocks, size, 2, rate, active, ahead = blockFrames)
        blocks.copyInto(out, 0, 0, size)
        fadeOut(out)
        position += blockFrames
    }

    /** The block at [made], into the second half of [blocks]. */
    private fun make() {
        val out = coming
        out.fill(0f)
        if (transition.effects) fx.begin(blockFrames, 2, rate) // its first call makes the reverb, on the audio thread
        val noiseOutWas = noiseOut
        val noiseInWas = noiseIn
        var n = 0
        while (n < blockFrames) {
            control(made + n, n, out)
            n += CONTROL
        }
        if (transition.effects || fx.ringing) fx.render(out, blockFrames, noiseOutWas, noiseOut, noiseInWas, noiseIn)
        out.copyInto(blocks, blockFrames * 2)
        sumsNext = made + blockFrames > blendStart && (made < blendEnd || fx.ringing)
        made += blockFrames
        if (settled == null && made > settledFrame) {
            // a stretched song wavers by some ms around its plan, so the plan says where it is
            settled = Settled(made, if (incomingStep == 1.0) inDeck.next.toDouble() else inDeck.wanted((made - origin).toDouble()))
        }
    }

    private fun control(at: Long, n: Int, out: FloatArray) {
        val t = (at - origin + CONTROL) / perSec
        transition.frameAt(t, frame)
        val outOn = at < outgoingEnd
        val inOn = at + CONTROL > heardFrame
        if (outOn) {
            outDeck.render(at - origin, CONTROL, a)
            if (at >= blendStart) {
                transition.echo?.let { outShelf.echoCatch(it.delaySec * pace, it.beats, it.feedback, it.cutSec, it.fromSec * pace, it.feedSec * pace) }
                if (transition.loopSongSec > 0) outShelf.loopStart(transition.loopOutputSec * pace)
            }
            outShelf.set(frame.outLowDb, frame.outHighDb, frame.outLowPassHz, frame.outHighPassHz, frame.outBassBand)
            outShelf.aimMid(frame.outMidDb)
        } else {
            a.fill(0f)
        }
        // an echo's repeats ring on after the deck stops
        if (outOn || transition.echo != null) outShelf.process(a, a.size, 2, rate)
        if (inOn) {
            inDeck.render(at - origin, CONTROL, b)
            if (late) inShelf.lateOpen()
            inShelf.set(frame.inLowDb, frame.inHighDb, frame.inLowPassHz, frame.inHighPassHz, frame.inBassBand)
            inShelf.aimMid(frame.inMidDb)
            inShelf.process(b, b.size, 2, rate)
        } else {
            b.fill(0f)
        }
        val heardIn = if (inOn) frame.gainIn else 0f
        // two faders up at once would clip: so a trim, but for a loop mix (its baseline) and where the next song starts at
        // full level (a trim had it 3 dB down there; the limiter is enough)
        val trim = if (mix.loopPlan != null || transition.echo != null || transition.plan.segue) 1f else 1f / sqrt(max(1f, frame.gainOut + heardIn))
        val toOut = frame.gainOut * trim
        val toIn = heardIn * trim
        val send = transition.effects
        for (i in 0 until CONTROL) {
            val x = (i + 1f) / CONTROL
            val go = gainOut + (toOut - gainOut) * x
            val gi = gainIn + (toIn - gainIn) * x
            for (c in 0..1) {
                val s = 2 * i + c
                val o = a[s] * go
                val p = b[s] * gi
                out[2 * n + s] = o + p
                if (send) {
                    fx.send(2 * n + s, o, frame.outSends[0], frame.outSends[1], frame.outSends[2])
                    fx.send(2 * n + s, p, frame.inSends[0], frame.inSends[1], frame.inSends[2])
                }
            }
        }
        gainOut = toOut
        gainIn = toIn
        noiseOut = frame.outNoise
        noiseIn = frame.inNoise
    }

    private fun fadeOut(out: FloatArray) {
        val from = fadeFrom
        if (position + blockFrames <= from) return
        for (f in max(0L, from - position).toInt() until blockFrames) {
            val g = 1f - min(1f, (position + f - from).toFloat() / fadeFrames)
            out[2 * f] *= g
            out[2 * f + 1] *= g
        }
    }

    companion object {
        /** The mix takes over this far into the plan's lead: 3 s before anything changes, enough for an echo's beat. */
        const val START_SEC = 1.0
        const val PRE_ROLL_SEC = 0.5

        /** Kept decoded past the plan's earliest hand-over: 20 s for the incoming song's player to load, the rest to get it in step. */
        const val HAND_OVER_ROOM_SEC = 25.0
        const val FADE_SEC = 0.025
        private const val CONTROL = 64
    }
}
