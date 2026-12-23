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
package org.simpmusic.fork.subsonic.model

import kotlinx.serialization.Serializable
import org.simpmusic.fork.subsonic.json.BlankAsNull
import org.simpmusic.fork.subsonic.json.RowsSerializer

/** A song (Subsonic's `Child`). Dates are ISO 8601 as the server wrote them, [duration] is in seconds. */
@Serializable
data class Song(
    val id: String,
    val title: String,
    @Serializable(BlankAsNull::class) val album: String? = null,
    @Serializable(BlankAsNull::class) val albumId: String? = null,
    @Serializable(BlankAsNull::class) val artist: String? = null,
    /** The first credited artist's; [artists] has them all. */
    @Serializable(BlankAsNull::class) val artistId: String? = null,
    @Serializable(RowsSerializer::class) val artists: List<ArtistRef> = emptyList(),
    val track: Int? = null,
    val discNumber: Int? = null,
    val year: Int? = null,
    @Serializable(BlankAsNull::class) val genre: String? = null,
    val duration: Int? = null,
    /** For [org.simpmusic.fork.subsonic.media.MediaAddresses.cover]. */
    @Serializable(BlankAsNull::class) val coverArt: String? = null,
    /** The original file's bytes, type and quality. Bit depth and sampling rate are 0 when the server doesn't know. */
    val size: Long? = null,
    @Serializable(BlankAsNull::class) val suffix: String? = null,
    @Serializable(BlankAsNull::class) val contentType: String? = null,
    val bitRate: Int? = null,
    val bitDepth: Int? = null,
    val samplingRate: Int? = null,
    val replayGain: ReplayGain? = null,
    /** When it was starred, or null. */
    @Serializable(BlankAsNull::class) val starred: String? = null,
    val userRating: Int? = null,
    val playCount: Long? = null,
    /** When it was last played. */
    @Serializable(BlankAsNull::class) val played: String? = null,
    @Serializable(BlankAsNull::class) val comment: String? = null,
    @Serializable(BlankAsNull::class) val musicBrainzId: String? = null,
) {
    val isStarred: Boolean get() = starred != null
}

/** Gains in dB to the ReplayGain 2.0 reference (-18 LUFS). */
@Serializable
data class ReplayGain(
    val trackGain: Double? = null,
    val albumGain: Double? = null,
    val trackPeak: Double? = null,
    val albumPeak: Double? = null,
) {
    /** The track's gain, else the album's. Some Navidrome versions send 0 for a missing tag, so 0 counts as none. */
    val gain: Double? get() = listOf(trackGain, albumGain).firstOrNull { it != null && it != 0.0 && it.isFinite() }
}
