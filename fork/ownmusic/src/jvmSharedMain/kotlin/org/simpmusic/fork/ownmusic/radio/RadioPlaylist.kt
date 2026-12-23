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
package org.simpmusic.fork.ownmusic.radio

import java.net.URI

/** Reads the small files that station addresses often lead to instead of the sound itself. */
internal object RadioPlaylist {
    fun isPlaylist(type: String?, address: String): Boolean {
        val kind = type.orEmpty().substringBefore(';').trim().lowercase()
        if (kind in TYPES) return true
        // Sound with a playlist's name is still sound, and endless.
        if (kind.startsWith("audio/") || kind.startsWith("video/")) return false
        return address.substringBefore('?').substringAfterLast('.').lowercase() in ENDINGS
    }

    fun isHls(text: String): Boolean = "#EXT-X-" in text

    /** The first stream in a `.pls` or `.m3u`. */
    fun firstStream(text: String, address: String): String? = text.lineSequence().map { it.trim() }.firstNotNullOfOrNull { line ->
        when {
            FILE.matches(line) -> line.substringAfter('=').trim()
            line.isEmpty() || line.startsWith("#") || line.startsWith("[") || '=' in line.substringBefore("://") -> null
            else -> line
        }?.let { absolute(it, address) }
    }

    /** What an HLS file lists: either other lists (one per quality), or the newest pieces of sound. */
    class Hls(val variants: List<String>, val pieces: List<Piece>, val seconds: Double, val ended: Boolean, val locked: Boolean)

    /** [start] is the header a piece needs before it when that isn't sent yet (`EXT-X-MAP`). */
    data class Piece(val number: Long, val address: String, val start: String?)

    fun hls(text: String, address: String): Hls {
        val variants = ArrayList<Pair<Long, String>>()
        val pieces = ArrayList<Piece>()
        var number = 0L
        var seconds = 5.0
        var bandwidth: Long? = null
        var start: String? = null
        var ended = false
        var locked = false
        for (line in text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }) {
            val value = line.substringAfter(':', "")
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> number = value.toLongOrNull() ?: 0
                line.startsWith("#EXT-X-TARGETDURATION:") -> seconds = value.toDoubleOrNull() ?: seconds
                line.startsWith("#EXT-X-STREAM-INF:") -> bandwidth = BANDWIDTH.find(value)?.groupValues?.get(1)?.toLongOrNull() ?: 0
                line.startsWith("#EXT-X-MAP:") -> start = ADDRESS.find(value)?.groupValues?.get(1)?.let { absolute(it, address) }
                line.startsWith("#EXT-X-KEY:") -> locked = "METHOD=NONE" !in value
                line.startsWith("#EXT-X-ENDLIST") -> ended = true
                line.startsWith("#") -> Unit
                bandwidth != null -> {
                    absolute(line, address)?.let { variants += bandwidth!! to it }
                    bandwidth = null
                }
                else -> absolute(line, address)?.let { pieces += Piece(number++, it, start) }
            }
        }
        return Hls(variants.sortedByDescending { it.first }.map { it.second }, pieces, seconds, ended, locked)
    }

    private fun absolute(link: String, base: String): String? =
        runCatching { URI(base).resolve(link.replace(" ", "%20")).toString() }.getOrNull()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }

    private val TYPES = setOf(
        "audio/x-scpls", "audio/scpls", "application/pls+xml", "audio/x-mpegurl", "audio/mpegurl", "application/x-mpegurl", "application/vnd.apple.mpegurl",
    )
    private val ENDINGS = setOf("pls", "m3u", "m3u8")
    private val FILE = Regex("File\\d+=.+", RegexOption.IGNORE_CASE)
    private val BANDWIDTH = Regex("(?<![A-Z-])BANDWIDTH=(\\d+)")
    private val ADDRESS = Regex("URI=\"([^\"]+)\"")
}
