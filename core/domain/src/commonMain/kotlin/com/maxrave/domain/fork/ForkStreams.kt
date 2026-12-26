/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlin.concurrent.Volatile

/** What our resolver is asked for: one song's audio, as near to [itag] as YouTube has. */
data class ForkStreamRequest(
    val videoId: String,
    val itag: Int,
    /** The listener's own session, or null signed out: nothing here needs one. */
    val cookie: String?,
    val visitorData: String?,
    val gl: String,
    val hl: String,
    /** Clients whose link already failed for this song, as [ForkStream.client] named them. */
    val skipClients: Set<String>,
    /** Where the solved YouTube players and their config are kept between runs. */
    val cacheDir: String?,
)

/** An audio link that has already served bytes to us. */
data class ForkStream(
    val client: String,
    val url: String,
    val itag: Int,
    val mimeType: String,
    val bitrate: Int,
    val loudnessDb: Double?,
    /** When the link stops working, on this device's clock even when that is wrong. Null when not known. */
    val expiresAtSeconds: Long? = null,
)

fun interface ForkStreamSource {
    /** Null when it has nothing playable; SimpMusic's own extractors are asked then. */
    suspend fun find(request: ForkStreamRequest): ForkStream?
}

/** Where the platform hands in our resolver. Null on iOS, which keeps SimpMusic's own way. */
object ForkStreams {
    @Volatile
    var source: ForkStreamSource? = null
}
