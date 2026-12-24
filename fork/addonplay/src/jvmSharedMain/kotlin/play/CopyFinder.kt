/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay.play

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
    /** @param limited nothing now, but an addon's request limit was in the way. */
    class Found(val ready: ReadyCopy?, val limited: Boolean)

    suspend fun find(addons: List<Addon>, song: Song, options: AddonOptions): Found {
        // An Atmos mix that waits for a stereo copy to say where it lies.
        var atmos: AddonCopy? = null
        var asked = addons
        repeat(MAX_COPIES) {
            val outcome = resolver.open(asked, song, if (atmos == null) options else options.copy(atmos = false))
            val copy = outcome.copy ?: return Found(null, outcome.limited).also { log(song, outcome.reports.joinToString { "${it.addonName}: ${it.notes}" }) }
            when (val verdict = check(copy, song, options.slackSec)) {
                is Verdict.Good -> {
                    val mix = atmos ?: copy.takeIf { it.format.atmos }
                    val ready = mix?.let { placed(it, song, verdict.ready.offsetSec) } ?: verdict.ready
                    return Found(ready, false).also { log(song, "takes $ready") }
                }

                is Verdict.Bad -> if (copy.format.atmos && verdict.refusal == ANOTHER) atmos = copy else {
                    log(song, "refuses $copy: ${verdict.refusal.why}")
                    resolver.refuse(song, copy, verdict.refusal)
                }

                // Its addon is left out this time only. Without any connection the others end here too.
                Verdict.NotReached -> {
                    log(song, "has no connection to $copy")
                    asked = asked.filterNot { it.id == copy.addonId }
                    if (asked.isEmpty()) return Found(null, false)
                }

                // Without YouTube's sound nothing can be compared, whichever copy it is.
                Verdict.Unknown -> return Found(null, false).also { log(song, "YouTube's sound couldn't be read") }
            }
        }
        return Found(null, false)
    }

    private sealed interface Verdict {
        class Good(val ready: ReadyCopy) : Verdict

        class Bad(val refusal: Refusal) : Verdict

        data object NotReached : Verdict

        data object Unknown : Verdict
    }

    private suspend fun check(copy: AddonCopy, song: Song, slackSec: Double): Verdict {
        val length = copy.durationSec ?: song.durationSec ?: 0.0
        for (part in PARTS) {
            val at = max(0.0, length * part - WindowFit.WINDOW_SEC / 2)
            // A slow server looks the same as a broken file, so once more before it is refused for good.
            val ours = try {
                reader.copy(copy, at, WindowFit.WINDOW_SEC) ?: reader.copy(copy, at, WindowFit.WINDOW_SEC)
            } catch (_: NotReached) {
                return Verdict.NotReached
            } ?: return Verdict.Bad(Refusal("couldn't be decoded"))
            CopyVerdict.refusal(copy.format, ours.codec, hasVideo = false, ours.durationSec, song.durationSec, slackSec)?.let { return Verdict.Bad(it) }
            // A pause in the song says nothing about it.
            if (isQuiet(ours.mono) && part != PARTS.last()) continue

            val (from, seconds) = WindowFit.youtubePart(at)
            val theirs = reader.youtube(song.id, from, seconds) ?: return Verdict.Unknown
            val match = WindowFit.match(theirs.mono, from, ours.mono, at) ?: return Verdict.Bad(ANOTHER)
            val format = copy.format.copy(
                codec = ours.codec ?: copy.format.codec,
                sampleRate = ours.sampleRate ?: copy.format.sampleRate,
                bitDepth = ours.bitDepth ?: copy.format.bitDepth,
                channels = ours.channels ?: copy.format.channels,
            )
            return Verdict.Good(ReadyCopy(song, copy, match.offsetSec, match.gainDb, format, now()))
        }
        return Verdict.Unknown
    }

    private suspend fun placed(mix: AddonCopy, song: Song, nearSec: Double): ReadyCopy? {
        val length = mix.durationSec ?: song.durationSec ?: return null
        val place = try {
            MixPlace(reader).find(song.id, mix, length, nearSec)
        } catch (_: NotReached) {
            null
        } ?: return null
        return ReadyCopy(song, mix, place.offsetSec, place.gainDb, mix.format, now())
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
