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

package org.simpmusic.fork.addonplay.files

import com.maxrave.logger.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.parts.CopyParts
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/** A copy whose address may be replaced by a newer one while it is read. */
class CopyLink(val copy: () -> AddonCopy, val renew: suspend () -> Boolean)

/**
 * The bytes of copies that are one file. A FLAC without an index makes a player look around in it, each time with a
 * request of its own: dozens for one start. What was read is kept, so that few of them reach the server.
 */
class CopyFiles(client: OkHttpClient, private val keep: Int) : Closeable {
    /** A server that stalls is asked again, see [open]: waiting longer rarely helped. */
    val http: OkHttpClient = client.newBuilder().readTimeout(STALL_SEC, TimeUnit.SECONDS).build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The song, the next one and a few that were tried. */
    private val files = LinkedHashMap<String, CopyFile>(8, 0.75f, true)

    init {
        // What a killed app left. Windows keeps one that another running app has open; elsewhere that app can still read it.
        File(System.getProperty("java.io.tmpdir").orEmpty())
            .listFiles { file -> file.name.startsWith(CopyFile.NAME) && file.name.endsWith(".tmp") }
            ?.forEach { it.delete() }
        // deleteOnExit alone leaves them: Windows doesn't delete an open file.
        Runtime.getRuntime().addShutdownHook(Thread { close() })
    }

    /** Deletes everything that was kept. */
    override fun close() {
        synchronized(files) {
            files.values.forEach { it.close() }
            files.clear()
        }
    }

    /** [link]'s file, or null when its server doesn't give parts of files; then it is to be read as it comes. */
    suspend fun of(
        link: CopyLink,
        from: Long,
    ): CopyFile? {
        val rest: suspend (Long, (Call) -> Unit) -> Response = { at, onCall ->
            open(link.renew, onCall) { CopyParts.request(link.copy(), link.copy().url).header("Range", "bytes=$at-").build() }
        }
        val url = link.copy().url
        synchronized(files) { files[url] }?.let {
            it.ask = rest
            return it
        }
        val first = rest(from) {}
        val size = CopyFile.sizeOf(first)
        if (first.code != PARTIAL || size == null || CopyFile.startOf(first) != from) {
            first.close()
            return null
        }
        val file = CopyFile(size, first.header("Content-Type"), scope, rest)
        synchronized(files) {
            files[url]?.let { other ->
                first.close()
                file.close()
                return other
            }
            files[url] = file
            // One that plays may be the oldest: it stays while a player reads it.
            files.entries.filter { it.value !== file && it.value.users.get() == 0 }.take(maxOf(files.size - keep, 0)).forEach {
                files.remove(it.key)
                it.value.close()
            }
        }
        file.begin(from, first)
        return file
    }

    /** Some servers refuse a request now and then, or let it hang, and answer the same one a moment later. */
    suspend fun open(
        renew: suspend () -> Boolean,
        onCall: (Call) -> Unit = {},
        request: suspend () -> Request,
    ): Response {
        var renewed = false
        var tries = 0
        while (true) {
            tries++
            val call = http.newCall(request())
            onCall(call)
            val asked = System.nanoTime()
            val answer =
                try {
                    call.answer()
                } catch (e: SocketTimeoutException) {
                    if (tries >= TRIES) throw e
                    Logger.w(TAG, "a copy's server gave no answer and is asked again")
                    continue
                }
            val ms = (System.nanoTime() - asked) / 1_000_000
            if (!answer.isSuccessful || ms > SLOW_MS) Logger.w(TAG, "a copy's server answered ${answer.code} after $ms ms")
            if (answer.isSuccessful || answer.code == RANGE_WRONG) return answer
            if (answer.code in EXPIRED) {
                if (renewed || !renew()) return answer
                renewed = true
                Logger.i(TAG, "a link had run out and was replaced")
            } else {
                if (tries >= TRIES) return answer
                delay(AGAIN_MS * tries)
            }
            answer.close()
        }
    }

    private companion object {
        const val TAG = "Addons"
        const val STALL_SEC = 10L
        const val SLOW_MS = 2000L
        const val TRIES = 3
        const val AGAIN_MS = 250L
        const val PARTIAL = 206
        const val RANGE_WRONG = 416
        val EXPIRED = setOf(401, 403, 404, 410)
    }
}
