/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.net

import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import okhttp3.Headers.Companion.headersOf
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

    /**
     * A busy addon with more than [SIT_OUT_MS] to go fails at once, so that another source is tried.
     *
     * @param retry wait out a 429, a lost connection or a server's short trouble and ask again, twice at most.
     *   Not for `/stream`, where every request counts: see `StreamLimiter`.
     */
    suspend fun get(addon: Addon, url: String, retry: Boolean = true): JsonObject {
        // Apart, so that a server's trouble leaves a busy addon its own two tries.
        var attempt = 0
        var busy = 0
        while (true) {
            // looked at again after each sleep: another request's 429 can have made the wait longer meanwhile
            while (true) {
                val left = (quietUntil[addon.base] ?: 0) - now()
                if (left > SIT_OUT_MS) throw AddonFailure.limit("asked too often, free in ${(left + 999) / 1000} s")
                if (left <= 0) break
                sleep(left)
            }
            val headers = mapOf("Accept" to "application/json", "User-Agent" to addon.userAgent)
            val reply = try {
                http.get(url, headers, MAX_BYTES, TIMEOUT_MS, once = !retry)
            } catch (e: AddonFailure) {
                if (!e.unreached || e.slow || !retry || attempt >= RETRIES) throw e
                sleep(MIN_WAIT_MS shl attempt++)
                continue
            }
            val retryAfter = reply.header("Retry-After")?.let(::secondsOf)
            if (reply.status >= 500 && reply.status !in LASTING && retry && attempt < RETRIES) {
                val wait = retryAfter?.let { (it * 1000).toLong() } ?: 0
                if (wait <= SIT_OUT_MS) {
                    sleep(wait.coerceAtLeast(MIN_WAIT_MS shl attempt++))
                    continue
                }
            }
            if (reply.status != 429) return read(reply)

            val wait = (retryAfter?.let { (it * 1000).toLong() } ?: (MIN_WAIT_MS shl busy)).coerceIn(MIN_WAIT_MS, MAX_WAIT_MS)
            // a shorter wait, answered to a request sent earlier, never ends a longer one
            quietUntil.merge(addon.base, now() + wait, ::maxOf)
            if (!retry || wait > SIT_OUT_MS || busy++ >= RETRIES) throw AddonFailure.down("asked too often (429)", 429, retryAfter)
        }
    }

    /** `Retry-After`: seconds, or the date it ends. */
    private fun secondsOf(retryAfter: String): Double? {
        val text = retryAfter.trim()
        text.toDoubleOrNull()?.let { seconds -> return seconds.takeIf { it.isFinite() && it >= 0 } }
        val date = runCatching { headersOf("Date", text).getDate("Date") }.getOrNull() ?: return null
        return ((date.time - now()) / 1000.0).coerceAtLeast(0.0)
    }

    private fun read(reply: Reply): JsonObject {
        val status = reply.status
        when {
            status == 404 -> throw AddonFailure.miss("not found (404)", 404)
            status >= 500 -> throw AddonFailure.down("server error ($status)", status)
            status == 401 && asksForItsOwnApp(reply.header("WWW-Authenticate").orEmpty()) ->
                throw AddonFailure.error(AddonFailure.OWN_APP, status)
            status !in 200..299 -> throw AddonFailure.error("refused ($status)", status)
            reply.truncated -> throw AddonFailure.error("answer too big", status)
        }
        val text = reply.body.toString(Charsets.UTF_8).removePrefix("\uFEFF").trim()
        if (text.isEmpty()) throw AddonFailure.error("empty answer", status)
        return runCatching { LenientJson.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: throw AddonFailure.error("not JSON", status)
    }

    /** A sign-in scheme that is not one of the web's own is an app's, and only that app can answer it. */
    private fun asksForItsOwnApp(challenge: String): Boolean {
        val scheme = challenge.trim().substringBefore(' ').lowercase()
        return scheme.isNotEmpty() && scheme !in WEB_SCHEMES
    }

    private companion object {
        /** IANA's list of HTTP authentication schemes, and the two Windows ones. */
        val WEB_SCHEMES = setOf(
            "basic", "bearer", "concealed", "digest", "dpop", "gnap", "hoba", "mutual", "negotiate", "ntlm", "oauth",
            "privatetoken", "scram-sha-1", "scram-sha-256", "vapid",
        )

        /** The whole call. Debrid-backed addons take 20 to 32 s for a file nobody asked for lately. */
        const val TIMEOUT_MS = 45_000L
        const val MAX_BYTES = 4_000_000
        const val RETRIES = 2

        /** The server errors that aren't over a moment later: it can't do what was asked. */
        val LASTING = setOf(501, 505)
        const val MIN_WAIT_MS = 500L
        const val MAX_WAIT_MS = 60_000L
        const val SIT_OUT_MS = 8_000L
    }
}
