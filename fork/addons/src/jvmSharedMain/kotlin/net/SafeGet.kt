/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.net

import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.atomic.AtomicInteger

/** A GET whose every hop is judged before it is asked (rulebook §1, "Redirects"). */
internal class SafeGet(private val wire: Wire, private val onceWire: Wire = wire) {
    private val _replies = AtomicInteger()

    /** Every answer counts, whatever it says: where there are new ones, the network was there. */
    val replies get() = _replies.get()

    /**
     * @param once for a request the server counts: it is never sent a second time.
     * @throws AddonFailure when a hop is refused, nothing answers, or [timeoutMs] has passed.
     */
    suspend fun get(url: String, headers: Map<String, String>, maxBytes: Int, timeoutMs: Long, once: Boolean = false): Reply =
        withTimeoutOrNull(timeoutMs) { follow(if (once) onceWire else wire, url, headers, maxBytes) } ?: throw AddonFailure.down("timed out")

    private suspend fun follow(wire: Wire, url: String, headers: Map<String, String>, maxBytes: Int): Reply {
        var at = url
        var send = headers
        repeat(MAX_REDIRECTS + 1) { hop ->
            Links.refusal(at)?.let { why -> throw if (hop == 0) AddonFailure.error(why) else AddonFailure.redirected(why) }
            val reply = try {
                wire.get(at, send, maxBytes)
            } catch (e: IOException) {
                // The class alone: OkHttp's messages can quote the address.
                throw AddonFailure.unreached("no connection (${e.javaClass.simpleName})", slow = e is InterruptedIOException)
            } catch (e: IllegalArgumentException) {
                throw AddonFailure.error("not a usable request")
            }
            _replies.incrementAndGet()
            if (reply.status !in REDIRECTS) return reply
            val from = at.toHttpUrlOrNull()
            // A target that isn't http at all (ftp:, intent:) resolves to nothing.
            val next = reply.header("Location")?.let { from?.resolve(it) } ?: throw AddonFailure.redirected("no usable address")
            // An addon's CDN may need its own headers; a sign-in is for the host it was made for.
            if (from != null && (next.host != from.host || next.port != from.port || next.scheme != from.scheme)) {
                send = send.filterKeys { !it.equals("Authorization", ignoreCase = true) }
            }
            at = next.toString()
        }
        throw AddonFailure.error("redirected too many times")
    }
}
