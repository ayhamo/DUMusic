/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.protocol

import kotlinx.serialization.json.JsonObject
import java.util.Base64

/**
 * The way apps share an addon without showing its host: base64 of `{"url":"…"}`, with or without
 * a `<name>-addon://` in front. People paste these, so they are read; none are made.
 */
internal object ShareCode {
    private val LINK = Regex("^[a-z][a-z0-9+.-]*-addon://", RegexOption.IGNORE_CASE)
    private val BASE64 = Regex("[A-Za-z0-9+/_-]{8,}={0,2}")

    /** The address inside [pasted], or null when it isn't a code (a plain address, say). */
    fun decode(pasted: String): String? {
        val raw = pasted.trim()
        if (raw.startsWith("{")) return addressIn(raw)
        val code = if (LINK.containsMatchIn(raw)) {
            raw.substringAfter("://").substringAfterLast('#').let { if ('?' in it) it.substringAfter('=') else it }
        } else {
            raw
        }.filterNot { it.isWhitespace() }
        if (!BASE64.matches(code)) return null
        val bytes = runCatching {
            Base64.getUrlDecoder().decode(code.trimEnd('=').replace('+', '-').replace('/', '_'))
        }.getOrNull() ?: return null
        val text = bytes.toString(Charsets.UTF_8).trim()
        return if (text.startsWith("{")) addressIn(text) else text.takeIf(::isAddress)
    }

    private fun addressIn(json: String): String? {
        val o = runCatching { LenientJson.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: return null
        return listOf("url", "baseUrl").map { o[it].text().trim() }.firstOrNull(::isAddress)
    }

    private fun isAddress(text: String) = text.startsWith("https://") || text.startsWith("http://")
}
