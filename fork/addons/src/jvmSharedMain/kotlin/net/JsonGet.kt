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
package org.simpmusic.fork.addons.net

import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import org.simpmusic.fork.addons.Addon
import org.simpmusic.fork.addons.protocol.LenientJson
import java.util.concurrent.ConcurrentHashMap

/** One JSON answer from an addon, with its status codes read as the rulebook says (§5). */
internal class JsonGet(
    private val http: SafeGet,
    private val now: () -> Long,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    /** After a 429 an addon is left alone, by every request, until this time. */
    private val quietUntil = ConcurrentHashMap<String, Long>()

    /** @param retryBusy wait out a 429 and ask again, twice at most. Not for `/stream`: see `StreamLimiter`. */
    suspend fun get(addon: Addon, url: String, retryBusy: Boolean = true): JsonObject {
        var attempt = 0
        while (true) {
            ((quietUntil[addon.base] ?: 0) - now()).takeIf { it > 0 }?.let { sleep(it) }
            val headers = mapOf("Accept" to "application/json", "User-Agent" to addon.userAgent)
            val reply = http.get(url, headers, MAX_BYTES, TIMEOUT_MS)
            if (reply.status != 429) return read(reply)

            val retryAfter = reply.header("Retry-After")?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
            val wait = (retryAfter?.let { (it * 1000).toLong() } ?: (MIN_WAIT_MS shl attempt)).coerceIn(MIN_WAIT_MS, MAX_WAIT_MS)
            quietUntil[addon.base] = now() + wait
            if (!retryBusy || attempt++ >= RETRIES) throw AddonFailure.down("asked too often (429)", 429, retryAfter)
        }
    }

    private fun read(reply: Reply): JsonObject {
        val status = reply.status
        when {
            status == 404 -> throw AddonFailure.miss("not found (404)", 404)
            status >= 500 -> throw AddonFailure.down("server error ($status)", status)
            status == 401 && reply.header("WWW-Authenticate").orEmpty().trim().startsWith("OwnApp", ignoreCase = true) ->
                throw AddonFailure.error(AddonFailure.OWN_APP, status)
            status !in 200..299 -> throw AddonFailure.error("refused ($status)", status)
            reply.truncated -> throw AddonFailure.error("answer too big", status)
        }
        val text = reply.body.toString(Charsets.UTF_8).removePrefix("\uFEFF").trim()
        if (text.isEmpty()) throw AddonFailure.error("empty answer", status)
        return runCatching { LenientJson.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: throw AddonFailure.error("not JSON", status)
    }

    private companion object {
        /** The whole call. Debrid-backed addons take 20 to 32 s for a file nobody asked for lately. */
        const val TIMEOUT_MS = 45_000L
        const val MAX_BYTES = 4_000_000
        const val RETRIES = 2
        const val MIN_WAIT_MS = 500L
        const val MAX_WAIT_MS = 8_000L
    }
}
