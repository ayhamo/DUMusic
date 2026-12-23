/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
