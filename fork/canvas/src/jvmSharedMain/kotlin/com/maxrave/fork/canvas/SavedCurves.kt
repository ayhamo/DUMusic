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
package com.maxrave.fork.canvas

/** The last few "Most replayed" curves: the player and the loop search want the same ones. A failed request is not kept. */
internal class SavedCurves {
    private val curves =
        object : LinkedHashMap<String, List<HeatMarker>?>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, List<HeatMarker>?>) = size > 30
        }

    fun get(
        videoId: String,
        ask: () -> List<HeatMarker>?,
    ): List<HeatMarker>? {
        synchronized(curves) { if (videoId in curves) return curves[videoId] }
        return ask().also { synchronized(curves) { curves[videoId] = it } }
    }
}
