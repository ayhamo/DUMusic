/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.limits

import kotlinx.serialization.json.JsonObject
import org.simpmusic.fork.addons.protocol.number
import org.simpmusic.fork.addons.protocol.text

/** How often an addon may be asked for a stream (rulebook §4a). */
data class StreamLimits(
    val streamsPerMinute: Int = 5,
    /** Files its service has to fetch first. */
    val uncachedPerHour: Int = 60,
    /** The field that says a file was there already. */
    val cachedMarker: String = "cached",
) {
    companion object {
        /** For an addon that says nothing: what TorBox-backed ones allow. */
        val DEFAULT = StreamLimits()

        internal fun read(o: JsonObject?): StreamLimits {
            fun count(key: String, default: Int) = o?.get(key).number()?.takeIf { it >= 1 }?.toInt() ?: default
            return StreamLimits(
                count("streamsPerMinute", DEFAULT.streamsPerMinute),
                count("uncachedPerHour", DEFAULT.uncachedPerHour),
                o?.get("cachedMarker").text().trim().ifEmpty { DEFAULT.cachedMarker },
            )
        }
    }
}

/** The user's choice for one addon. */
enum class LimitChoice {
    /** What the addon declares, or [StreamLimits.DEFAULT], lowered by what a "too often" answer taught. */
    AUTOMATIC,

    /** 5 a minute, 60 uncached an hour. */
    TORBOX,

    /** 2 a minute, 30 uncached an hour. */
    GENTLE,
    NONE,
    ;

    internal fun over(declared: StreamLimits): StreamLimits? = when (this) {
        AUTOMATIC -> declared
        TORBOX -> declared.copy(streamsPerMinute = 5, uncachedPerHour = 60)
        GENTLE -> declared.copy(streamsPerMinute = 2, uncachedPerHour = 30)
        NONE -> null
    }
}
