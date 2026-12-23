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
package fork.analysis.apple

import fork.automix.plan.ForkV2Json

/** A song as Apple Music's own analysis describes it; times are seconds on Apple's copy. */
class AppleSong(
    val id: String,
    val durationSec: Double,
    val beats: DoubleArray,
    val bars: DoubleArray,
    /** Such as "F#" and "minor"; null when Apple gives none. */
    val tonic: String?,
    val mode: String?,
    /** Null when Apple says nothing about the singing. */
    val vocals: List<Voice>?,
) {
    class Voice(val from: Double, val to: Double, val strength: String)

    companion object {
        /** From the JSON of an `audio-analysis` row's `attributes`. */
        fun of(id: String, durationSec: Double, attributes: Map<*, *>): AppleSong {
            val beats = attributes["beats"] as? Map<*, *>
            val key = (attributes["key"] as? Map<*, *>)?.get("main") as? Map<*, *>
            return AppleSong(
                id = id,
                durationSec = durationSec,
                beats = times(beats?.get("beatsInMilliseconds")),
                bars = times(beats?.get("barsInMilliseconds")),
                tonic = key?.get("tonic") as? String,
                mode = key?.get("mode") as? String,
                vocals = (attributes["vocalActivity"] as? List<*>)?.mapNotNull(::voice),
            )
        }

        fun parse(json: String): Any? = ForkV2Json.parse(json)

        private fun voice(row: Any?): Voice? {
            val m = row as? Map<*, *> ?: return null
            val from = (m["startInMilliseconds"] as? Number)?.toDouble() ?: return null
            val to = (m["endInMilliseconds"] as? Number)?.toDouble() ?: return null
            return Voice(from / 1000, to / 1000, m["strength"] as? String ?: "none")
        }

        private fun times(list: Any?): DoubleArray =
            (list as? List<*>).orEmpty().mapNotNull { (it as? Number)?.toDouble() }.filter { it.isFinite() && it >= 0 }
                .distinct().sorted().map { it / 1000 }.toDoubleArray()
    }
}
