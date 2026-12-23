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
package org.simpmusic.fork.addons.protocol

import kotlinx.serialization.json.JsonObject
import java.util.Base64

/**
 * The way apps share an addon without showing its host: base64 of `{"url":"…"}`, with or without
 * a `some-app-addon://` in front. People paste these, so they are read; none are made.
 */
internal object ShareCode {
    private val BASE64 = Regex("[A-Za-z0-9+/_-]{8,}={0,2}")

    /** The address inside [pasted], or null when it isn't a code (a plain address, say). */
    fun decode(pasted: String): String? {
        val raw = pasted.trim()
        if (raw.startsWith("{")) return addressIn(raw)
        val code = if ("-addon://" in raw) {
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
