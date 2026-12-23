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
