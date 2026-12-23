/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** One step of YouTube's "Most replayed" curve, its height from 0 to 1. */
internal data class HeatMarker(
    val startMs: Long,
    val lengthMs: Long,
    val height: Double,
)

/** The curve in a `next` answer. Null when there is none, or one too short to mean anything. */
internal fun heatMarkers(next: JsonObject): List<HeatMarker>? =
    (next.at("frameworkUpdates", "entityBatchUpdate", "mutations") as? JsonArray)
        .orEmpty()
        .map { it.at("payload", "macroMarkersListEntity", "markersList") }
        .filter { it.text("markerType") == "MARKER_TYPE_HEATMAP" }
        .mapNotNull { it.field("markers") as? JsonArray }
        .firstOrNull { it.size >= 10 }
        ?.map { marker ->
            fun number(name: String) = marker.text(name)?.toDoubleOrNull() ?: 0.0
            HeatMarker(number("startMillis").toLong(), number("durationMillis").toLong(), number("intensityScoreNormalized"))
        }

/** Where the part people replay most begins, or null when nothing stands out. */
internal fun mostReplayedMs(
    markers: List<HeatMarker>?,
    durationMs: Long,
): Long? {
    if (markers == null || markers.size < 10) return null
    val curve = markers.sortedBy { it.startMs }
    val step = curve.map { it.lengthMs }.sorted()[curve.size / 2]
    if (step <= 0) return null
    return BestPart.peakMs(DoubleArray(curve.size) { curve[it].height.coerceIn(0.0, 1.0) }, step, durationMs).takeIf { it >= 0 }
}
