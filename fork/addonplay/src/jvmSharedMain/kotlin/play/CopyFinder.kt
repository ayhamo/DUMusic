/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay.play

import com.maxrave.domain.fork.addons.ComingCopy
import com.maxrave.domain.fork.addons.ComingCopy.Step
import com.maxrave.logger.Logger
import org.simpmusic.fork.addons.Addon
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.AddonResolver
import org.simpmusic.fork.addons.Song
import org.simpmusic.fork.addons.check.CopyVerdict
import org.simpmusic.fork.addons.check.Refusal
import org.simpmusic.fork.addons.fit.WindowFit
import org.simpmusic.fork.addons.resolve.AddonOptions
import kotlin.math.max
import kotlin.math.sqrt

/** Finds a song's copy and compares its sound with YouTube's before anyone may play it. */
internal class CopyFinder(private val resolver: AddonResolver, private val reader: SoundReader, private val now: () -> Long) {
    /**
     * @param limited nothing now, but an addon's request limit was in the way.
     * @param down nothing now, but an addon or its file couldn't be reached.
     */
    class Found(val ready: ReadyCopy?, val limited: Boolean = false, val down: Boolean = false)

    /** Says with [at] what it is doing. */
    suspend fun find(addons: List<Addon>, song: Song, options: AddonOptions, at: (ComingCopy) -> Unit = {}): Found {
        // An Atmos mix that waits for a stereo copy to say where it lies.
        var atmos: AddonCopy? = null
        var asked = addons
        var lost = false
        repeat(MAX_COPIES) {
            at(ComingCopy(Step.ASKING, lossless = false))
            val outcome = resolver.open(asked, song, if (atmos == null) options else options.copy(atmosWaits = true))
            // Also when another addon has rows: none of them may pass.
            lost = lost || outcome.down
            val copy = outcome.copy ?: return Found(null, outcome.limited, lost).also { log(song, outcome.reports.joinToString { "${it.addonName}: ${it.notes}" }) }
            when (val verdict = check(copy, song, options.slackSec, at)) {
                is Verdict.Good -> {
                    val mix = atmos ?: copy.takeIf { it.format.atmos }
                    val best = mix?.let { placed(it, song, verdict.ready.offsetSec) } ?: verdict
                    val refusal = wrongLength(best, song, options.slackSec)
                    if (refusal != null) {
                        log(song, "refuses ${best.ready}: ${refusal.why}")
                        resolver.refuse(song, best.ready.copy, refusal)
                    }
                    // The stereo copy that placed a refused mix plays itself.
                    val ready = if (refusal == null) best.ready else verdict.ready.takeIf { !it.format.atmos }
                    if (ready != null) return Found(ready).also { log(song, "takes $ready") }
                }

                is Verdict.Bad -> if (copy.format.atmos && verdict.refusal == ANOTHER) atmos = copy else {
                    log(song, "refuses $copy: ${verdict.refusal.why}")
                    resolver.refuse(song, copy, verdict.refusal)
                }

                // Its addon is left out this time only. Without any connection the others end here too.
                Verdict.NotReached -> {
                    log(song, "has no connection to $copy")
                    lost = true
                    asked = asked.filterNot { it.id == copy.addonId }
                    if (asked.isEmpty()) return Found(null, down = true)
                }

                // Without YouTube's sound nothing can be compared, whichever copy it is.
                Verdict.Unknown -> return Found(null, down = lost).also { log(song, "YouTube's sound couldn't be read") }
            }
        }
        return Found(null, down = lost)
    }

    private sealed interface Verdict {
        /** @param durationSec the file's length, when known. */
        class Good(val ready: ReadyCopy, val durationSec: Double?) : Verdict

        class Bad(val refusal: Refusal) : Verdict

        data object NotReached : Verdict

        data object Unknown : Verdict
    }

    private suspend fun check(copy: AddonCopy, song: Song, slackSec: Double, say: (ComingCopy) -> Unit): Verdict {
        val lossless = copy.format.isLossless()
        val length = copy.durationSec ?: song.durationSec ?: 0.0
        for (part in PARTS) {
            val at = max(0.0, length * part - WindowFit.WINDOW_SEC / 2)
            say(ComingCopy(Step.GETTING, lossless))
            // A slow server looks the same as a broken file, so once more before it is refused for good.
            val ours = try {
                reader.copy(copy, at, WindowFit.WINDOW_SEC) ?: reader.copy(copy, at, WindowFit.WINDOW_SEC)
            } catch (_: NotReached) {
                return Verdict.NotReached
            } ?: return Verdict.Bad(Refusal("couldn't be decoded"))
            CopyVerdict.refusal(copy.format, ours.codec, hasVideo = false, ours.durationSec, song.durationSec, slackSec)?.let { return Verdict.Bad(it) }
            // A pause in the song says nothing about it.
            if (isQuiet(ours.mono) && part != PARTS.last()) continue

            say(ComingCopy(Step.FITTING, lossless))
            val (from, seconds) = WindowFit.youtubePart(at)
            val theirs = reader.youtube(song.id, from, seconds) ?: return Verdict.Unknown
            val match = WindowFit.match(theirs.mono, from, ours.mono, at) ?: return Verdict.Bad(ANOTHER)
            val format = copy.format.copy(
                codec = ours.codec ?: copy.format.codec,
                sampleRate = ours.sampleRate ?: copy.format.sampleRate,
                bitDepth = ours.bitDepth ?: copy.format.bitDepth,
                channels = ours.channels ?: copy.format.channels,
            )
            return Verdict.Good(ReadyCopy(song, copy, match.offsetSec, match.gainDb, format, now()), ours.durationSec ?: copy.durationSec)
        }
        return Verdict.Unknown
    }

    private suspend fun placed(mix: AddonCopy, song: Song, nearSec: Double): Verdict.Good? {
        val length = mix.durationSec ?: song.durationSec ?: return null
        val place = try {
            MixPlace(reader).find(song.id, mix, length, nearSec)
        } catch (_: NotReached) {
            null
        } ?: return null
        return Verdict.Good(ReadyCopy(song, mix, place.offsetSec, place.gainDb, mix.format, now()), place.durationSec ?: mix.durationSec)
    }

    /** An Atmos mix's length is judged once more when it is known where the song begins in it. */
    private fun wrongLength(found: Verdict.Good, song: Song, slackSec: Double): Refusal? {
        val ready = found.ready.takeIf { it.format.atmos } ?: return null
        val length = found.durationSec?.minus(ready.offsetSec)
        return CopyVerdict.refusal(ready.format, codec = null, hasVideo = false, length, song.durationSec, slackSec)
    }

    private fun isQuiet(sound: FloatArray): Boolean {
        val power = sound.fold(0.0) { sum, x -> sum + x * x } / max(1, sound.size)
        return sqrt(power) < QUIET
    }

    /** Copies and reports show hosts only, never an address. */
    private fun log(song: Song, what: String) = Logger.i("Addons", "${song.id}: $what")

    private companion object {
        /** The first and at most four more. */
        const val MAX_COPIES = 5
        val PARTS = listOf(0.3, 0.6)
        const val QUIET = 0.003
        val ANOTHER = Refusal("another recording")
    }
}
