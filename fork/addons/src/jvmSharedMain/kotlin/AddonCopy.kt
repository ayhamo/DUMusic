/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons

import org.simpmusic.fork.addons.net.Links

enum class Transport { FILE, HLS, DASH }

/**
 * A copy of the song that passed every check, for a player to open.
 *
 * Open a [Transport.FILE] whole: SimpMusic reads its own streams in 5 MB pieces, and a longer FLAC
 * goes silent after the first one. Send [requestHeaders] and nothing else, and follow a redirect only
 * where `Links.refusal` allows it.
 */
class AddonCopy(
    val addonId: String,
    val addonName: String,
    val addonHost: String,
    val rowId: String,
    /** What to open. It may be signed and short-lived (about 5 minutes): never store, log or show it. */
    val url: String,
    /** The addon's own headers for this file. They may hold a key. */
    val headers: Map<String, String>,
    val userAgent: String,
    val transport: Transport,
    val format: AudioFormat,
    /** For DASH: the one Representation to play. The player must not choose another. */
    val representationId: String?,
    val durationSec: Double?,
    val sizeBytes: Long?,
    /** The addon said the file came from its service's cache. */
    val cached: Boolean,
    /** True when [format] was read from the file or manifest itself, false when it is the addon's word. */
    val verified: Boolean,
    /** Why this copy was chosen, in words fit for a log or a details screen. */
    val why: String,
) {
    /** Sizes are asked for uncompressed, or a compressed answer's would be wrong. */
    val requestHeaders: Map<String, String>
        get() = headers + mapOf("User-Agent" to userAgent, "Accept-Encoding" to "identity")

    override fun toString() = "AddonCopy($addonName, ${Links.shownHost(url)}, ${format.summary}, $why)"
}

/** What a copy sounds like, as far as it is known. */
data class AudioFormat(
    /** `flac`, `alac`, `mp3`, `aac`, `eac3-joc`…, in lower case. */
    val codec: String? = null,
    val tier: Tier? = null,
    val bitDepth: Int? = null,
    val sampleRate: Int? = null,
    val kbps: Int? = null,
    val channels: Int? = null,
    val atmos: Boolean = false,
) {
    val summary: String
        get() = listOfNotNull(
            if (atmos) "Dolby Atmos" else codec?.uppercase(),
            bitDepth?.let { "$it-bit" },
            sampleRate?.let { "${(it / 1000.0).toString().removeSuffix(".0")} kHz" },
            kbps?.let { "$it kbps" },
        ).joinToString(" ").ifEmpty { "unknown format" }
}
