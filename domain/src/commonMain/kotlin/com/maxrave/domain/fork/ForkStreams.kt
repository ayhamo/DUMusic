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
