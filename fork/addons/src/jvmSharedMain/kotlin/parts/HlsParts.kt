/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.parts

import org.simpmusic.fork.addons.check.HlsText
import org.simpmusic.fork.addons.check.ManifestLinks
import org.simpmusic.fork.addons.check.ManifestRefused

/** The parts of a media playlist that `HlsRead` has already accepted. */
internal class HlsParts(private val links: ManifestLinks) {
    fun list(at: String, text: String): CopyParts {
        val lines = HlsText.lines(text)
        val parts = ArrayList<CopyParts.Part>()
        val init = lines.firstOrNull { it.startsWith("#EXT-X-MAP") }?.let(HlsText::attributes)
        init?.let { map ->
            val (length, offset) = map["BYTERANGE"]?.let { range(it, 0) } ?: (null to 0L)
            parts += CopyParts.Part(links.resolve(at, map["URI"] ?: throw ManifestRefused(ManifestRefused.UNREADABLE)), offset, length)
        }
        var seconds = 0.0
        var range: String? = null
        // A range without an offset follows on the one before it.
        var follows = 0L
        for (line in lines) {
            when {
                line.startsWith("#EXTINF:") -> seconds = line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                line.startsWith("#EXT-X-BYTERANGE:") -> range = line.substringAfter(':')
                line.isEmpty() || line.startsWith("#") -> Unit
                else -> {
                    val (length, offset) = range?.let { range(it, follows) } ?: (null to 0L)
                    follows = offset + (length ?: 0)
                    parts += CopyParts.Part(links.resolve(at, line), offset, length, seconds)
                    range = null
                }
            }
        }
        if (parts.none { it.seconds > 0 }) throw ManifestRefused(ManifestRefused.UNREADABLE)
        return CopyParts(init != null, parts)
    }

    /** `length[@offset]`. */
    private fun range(text: String, follows: Long): Pair<Long, Long> {
        val length = text.substringBefore('@').trim().toLongOrNull()?.takeIf { it > 0 } ?: throw ManifestRefused(ManifestRefused.UNREADABLE)
        return length to (if ('@' in text) text.substringAfter('@').trim().toLongOrNull() ?: 0 else follows)
    }
}
