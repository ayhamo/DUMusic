/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay.save

import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import org.simpmusic.fork.addonplay.files.stoppable
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.parts.CopyParts
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

/** Loads a whole copy into one file. */
internal class CopyFetch(private val http: OkHttpClient) {
    /** @param progress in percent, or null while the size isn't known. */
    suspend fun load(copy: AddonCopy, to: File, progress: (Int?) -> Unit) = http.stoppable { client ->
        val parts = CopyParts.of(copy, client).parts
        to.outputStream().use { out ->
            parts.forEachIndexed { i, part ->
                client.newCall(CopyParts.request(copy, part.url, part.offset, part.length).build()).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("the server answered ${response.code}")
                    // A server that ignores the range sends the file from its start.
                    if (!part.isWhole && response.code != 206) throw IOException("the server sends no parts")
                    val size = response.header("Content-Length")?.toLongOrNull()
                    val input = response.body.byteStream()
                    val buffer = ByteArray(1 shl 16)
                    var done = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        done += read
                        val share = if (size != null && size > 0) done.toDouble() / size else if (parts.size > 1) 0.0 else null
                        progress(share?.let { ((i + it) / parts.size * 100).toInt().coerceIn(0, 100) })
                    }
                    if (done == 0L || size != null && done != size) throw IOException("the file came incomplete")
                }
            }
        }
    }
}
