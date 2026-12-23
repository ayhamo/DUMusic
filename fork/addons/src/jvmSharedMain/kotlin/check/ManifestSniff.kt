/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.check

/** Whether an answer that was announced as a file is a playlist or manifest (rulebook §8.1.6). */
internal object ManifestSniff {
    private val DASH_ROOT = Regex("<([A-Za-z0-9_]+:)?MPD[ \\t\\r\\n>]", RegexOption.IGNORE_CASE)
    private const val LOOK_AT = 4096

    fun isManifest(contentType: String?, head: ByteArray): Boolean {
        val type = contentType.orEmpty().lowercase()
        if ("mpegurl" in type || "dash+xml" in type) return true
        val text = start(head)
        return text.startsWith("#EXTM3U") || isDash(text)
    }

    fun isDash(text: String) = text.startsWith("<") && DASH_ROOT.containsMatchIn(text.take(LOOK_AT))

    /** The first characters without a BOM or leading space. */
    fun start(head: ByteArray): String =
        String(head, 0, minOf(head.size, LOOK_AT), Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
}
