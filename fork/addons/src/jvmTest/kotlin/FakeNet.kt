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
package org.simpmusic.fork.addons

import kotlinx.coroutines.delay
import org.simpmusic.fork.addons.net.Reply
import org.simpmusic.fork.addons.net.Wire
import java.util.concurrent.CopyOnWriteArrayList

/** Answers for https hosts without a network, and writes down what was asked. */
internal class FakeNet : Wire {
    class Asked(val url: String, val headers: Map<String, String>)

    class Answer(val status: Int = 200, val body: ByteArray = ByteArray(0), val headers: Map<String, String> = emptyMap(), val delayMs: Long = 0)

    val asked = CopyOnWriteArrayList<Asked>()
    private val routes = mutableListOf<Pair<String, (String) -> Answer>>()

    /** The latest route whose text the address holds answers. */
    fun on(part: String, answer: (String) -> Answer) {
        routes.add(0, part to answer)
    }

    fun json(part: String, text: String, delayMs: Long = 0) = on(part) { Answer(body = text.toByteArray(), delayMs = delayMs) }

    fun file(part: String, body: ByteArray, type: String = "audio/flac") = on(part) { Answer(body = body, headers = mapOf("Content-Type" to type)) }

    fun count(part: String) = asked.count { part in it.url }

    override suspend fun get(url: String, headers: Map<String, String>, maxBytes: Int): Reply {
        asked += Asked(url, headers)
        val answer = routes.firstOrNull { it.first in url }?.second?.invoke(url) ?: Answer(404)
        delay(answer.delayMs)
        val range = headers["Range"]?.removePrefix("bytes=")?.split('-')?.map { it.toInt() }
        if (answer.status != 200 || range == null) {
            return Reply(url, answer.status, { answer.headers[it] }, answer.body.copyOf(minOf(maxBytes, answer.body.size)), answer.body.size > maxBytes)
        }
        val from = minOf(range[0], answer.body.size)
        val part = answer.body.copyOfRange(from, minOf(range[1] + 1, answer.body.size))
        val all = answer.headers + ("Content-Range" to "bytes $from-${from + part.size - 1}/${answer.body.size}")
        return Reply(url, 206, { all[it] }, part)
    }
}
