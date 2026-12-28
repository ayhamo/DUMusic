/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.analysis.apple.AppleSong
import fork.analysis.apple.AppleTimes
import fork.analysis.apple.OnsetEnvelope
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Analysis.BeatSide
import fork.automix.plan.ForkV2BarPhase

/** Everything the planner needs to know about one decoded song. Slow: call it from a background thread. */
class SongAnalyzer(beats: BeatModel, vocals: VocalModel) {
    private val beatFinder = BeatFinder(beats)
    private val singer = VocalSinger(vocals)

    /**
     * [apple]: the same song's analysis from Apple Music. It stands in for our models where its beats prove to lie on
     * this copy; [note] is told whether they did. [measured] is called before the beats, the key and the vocals are looked for.
     */
    fun analyse(id: String, song: SongAudio, apple: AppleSong? = null, note: (String) -> Unit = {}, measured: () -> Unit = {}, wanted: StillWanted = {}): ForkV2Analysis {
        require(song.seconds <= LONGEST_SEC) { "longer than ${LONGEST_SEC / 60} minutes" }
        val a = ForkV2Analysis()
        a.fileKey = id
        a.analysisVersion = VERSION
        a.durationSec = song.seconds

        val levels = Levels(MONO_RATE.toDouble())
        val low = LowEnd(MONO_RATE.toDouble())
        val pitches = Pitches(MONO_RATE.toDouble())
        val onsets = apple?.let { OnsetEnvelope(MONO_RATE) }
        song.mono(MONO_RATE, 0.0, song.seconds, wanted) {
            levels.push(it.toDouble())
            low.push(it.toDouble())
            pitches.push(it)
            onsets?.push(it)
        }
        low.finish(a)
        pitches.finish(a)
        measured()

        val windows = VocalSinger.windows(song.seconds)
        if (apple != null && onsets != null) {
            val times = AppleTimes.check(apple, onsets.finish(), song.seconds)
            note("Apple Music's analysis ${if (times.offsetSec != null) "used" else "not used"}: ${times.why}")
            times.offsetSec?.let { offset -> if (AppleTimes.write(apple, offset, windows, a)) a.analysisVersion = VERSION + AppleTimes.VERSION }
        }
        if (a.headBeats == null || (song.seconds > BEATS_SEC && a.tailBeats == null)) findBeats(song, a, wanted)
        if (a.keyName == null) findKey(song, a, wanted)
        if (a.vocals.isEmpty()) {
            for (from in windows) {
                wanted()
                a.vocals.add(singer.voice(song, from))
            }
        }
        levels.finish(a)
        return ForkV2BarPhase.apply(a)
    }

    /** [before], made with the singing model before this one, with only who sings looked for again. */
    fun singAgain(before: ForkV2Analysis, song: SongAudio, wanted: StillWanted = {}): ForkV2Analysis {
        val a = before.copy()
        a.vocals = ArrayList()
        for (from in VocalSinger.windows(song.seconds)) {
            wanted()
            a.vocals.add(singer.voice(song, from))
        }
        a.analysisVersion = before.analysisVersion?.replaceFirst(SINGER_BEFORE, VERSION)
        return a
    }

    /** Fills the opening's and the end's beats, each only where it is missing. */
    private fun findBeats(song: SongAudio, a: ForkV2Analysis, wanted: StillWanted) {
        val length = song.seconds
        if (a.headBeats == null) {
            beatFinder.beats(song, 0.0, minOf(BEATS_SEC, length), wanted)?.let { side ->
                a.headBeats = side
                val grid = BeatGrid.grid(side)
                a.bpm = grid.bpm
                a.beatIntervalSec = grid.beatIntervalSec
                a.firstDownbeatSec = grid.firstDownbeatSec
                a.gridConfidence = grid.gridConfidence
            }
        }
        if (a.tailBeats == null) {
            a.tailBeats = if (length <= BEATS_SEC) a.headBeats else lastBeats(song, wanted)
            a.tailGrid = a.tailBeats?.let(BeatGrid::grid)
        }
    }

    /** The last minute's beats; a song that ends without a beat is read a minute earlier. */
    private fun lastBeats(song: SongAudio, wanted: StillWanted): BeatSide? {
        val from = song.seconds - BEATS_SEC
        return beatFinder.beats(song, from, song.seconds, wanted)
            ?: if (from >= BEATS_SEC) beatFinder.beats(song, from - BEATS_SEC, from, wanted) else null
    }

    private fun findKey(song: SongAudio, a: ForkV2Analysis, wanted: StillWanted) {
        val key = KeyFinder()
        song.mono(KeyFinder.RATE, 0.0, song.seconds, wanted, key::push)
        key.finish(a)
    }

    companion object {
        /** A change to what is measured raises this, and saved analyses are made again. */
        const val VERSION = "simp.2"

        /** The same but for the singing model. The next change to anything else has to drop it. */
        const val SINGER_BEFORE = "simp.1"

        /** Longer recordings (DJ sets, whole albums) aren't analysed. */
        const val LONGEST_SEC = 900.0

        /** The beat model reads this much of the opening and of the end. */
        internal const val BEATS_SEC = 59.0
        private const val MONO_RATE = BeatSpectrogram.RATE
    }
}
