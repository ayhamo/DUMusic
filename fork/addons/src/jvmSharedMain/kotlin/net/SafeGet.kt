/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.net

import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException

/** A GET whose every hop is judged before it is asked (rulebook §1, "Redirects"). */
internal class SafeGet(private val wire: Wire) {
    /**
     * @throws AddonFailure when a hop is refused, nothing answers, or [timeoutMs] has passed.
     */
    suspend fun get(url: String, headers: Map<String, String>, maxBytes: Int, timeoutMs: Long): Reply =
        withTimeoutOrNull(timeoutMs) { follow(url, headers, maxBytes) } ?: throw AddonFailure.down("timed out")

    private suspend fun follow(url: String, headers: Map<String, String>, maxBytes: Int): Reply {
        var at = url
        var send = headers
        repeat(MAX_REDIRECTS + 1) { hop ->
            Links.refusal(at)?.let { why -> throw if (hop == 0) AddonFailure.error(why) else AddonFailure.redirected(why) }
            val reply = try {
                wire.get(at, send, maxBytes)
            } catch (e: IOException) {
                // The class alone: OkHttp's messages can quote the address.
                throw AddonFailure.down("no connection (${e.javaClass.simpleName})")
            } catch (e: IllegalArgumentException) {
                throw AddonFailure.error("not a usable request")
            }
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
