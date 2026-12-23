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
package org.simpmusic.fork.addons.protocol

import kotlinx.serialization.json.JsonObject
import org.simpmusic.fork.addons.Tier
import org.simpmusic.fork.addons.pick.Isrc

/** One row of an addon's search answer (rulebook §3). */
internal data class SearchRow(
    val id: String,
    val title: String,
    val artist: String = "",
    val album: String? = null,
    /** Null when not stated. */
    val durationSec: Double? = null,
    val explicit: Boolean? = null,
    val isrc: String? = null,
    val atmos: Boolean = false,
    val formatText: String = "",
    /** Whether the row says its service holds the file already; null when it says nothing. */
    val cached: Boolean? = null,
    /** A direct link, used only when `/stream` has nothing. */
    val streamUrl: String? = null,
) {
    val tier: Tier? get() = Tier.of(formatText)
    val kbps: Int? get() = QualityText.kbps(formatText)

    override fun toString() = "SearchRow($id)"

    companion object {
        /** @param cachedMarker the word a cached row carries, see `StreamLimits`. */
        fun read(o: JsonObject, cachedMarker: String = "cached"): SearchRow {
            val format = o["format"].text()
            val quality = o["audioQuality"].text()
            val modes = listOf(o["audioMode"].text(), format, quality) + o["audioModes"].items().map { it.text() }
            return SearchRow(
                id = o["id"].text(),
                title = o["title"].text(),
                artist = o["artist"].text(),
                album = o["album"].text().ifBlank { null },
                durationSec = o["duration"].number()?.takeIf { it > 0 },
                explicit = o["explicit"].flag(),
                isrc = Isrc.of(o["isrc"].text()),
                atmos = listOf("atmos", "isAtmos", "isAtmosOnly").any { o[it].flag() == true } || Atmos.isNamedIn(modes),
                formatText = "$format $quality",
                cached = cached(o, cachedMarker.lowercase()),
                streamUrl = o["streamURL"].text().trim().ifEmpty { null },
            )
        }

        /** A flag, or NullBeat's text on a row: "⚡ Cached - 21.2MB". */
        private fun cached(o: JsonObject, marker: String): Boolean? {
            listOf(marker, "cached", "isCached").firstNotNullOfOrNull { o[it].flag() }?.let { return it }
            val said = listOf("infotext", "infoText", marker, "cached").map { o[it].text().lowercase() }.filter { it.isNotBlank() }
            if (said.isEmpty()) return null
            return said.any { marker in it && listOf("not $marker", "not-$marker", "un$marker").none { no -> no in it } }
        }
    }
}
