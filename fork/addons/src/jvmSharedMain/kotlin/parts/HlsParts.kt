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
