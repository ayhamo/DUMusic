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
package org.simpmusic.fork.addons.parts

import okhttp3.OkHttpClient
import okhttp3.Request
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.Transport
import org.simpmusic.fork.addons.check.ManifestLinks
import org.simpmusic.fork.addons.check.ManifestRefused
import org.simpmusic.fork.addons.net.Links
import java.io.IOException

/**
 * What a copy is made of, in order. Joined, the parts are one file: that is what a download writes, and what a
 * player gets that can't read the copy's own manifest.
 */
class CopyParts(
    /** True when the first part only describes the sound and has none. */
    val hasInit: Boolean,
    val parts: List<Part>,
) {
    /** @param length null: to the end. */
    class Part(val url: String, val offset: Long = 0, val length: Long? = null, val seconds: Double = 0.0) {
        val isWhole get() = offset == 0L && length == null

        /** It may be signed. */
        override fun toString() = "Part(${Links.shownHost(url)}, $offset, $length)"
    }

    companion object {
        private const val MANIFEST_BYTES = 2L * 1024 * 1024

        /**
         * Reads [copy]'s manifest again where it has one. Blocks.
         *
         * @param http from `copyClient`.
         * @throws IOException in words without an address.
         */
        fun of(copy: AddonCopy, http: OkHttpClient): CopyParts = when (copy.transport) {
            Transport.FILE -> CopyParts(false, listOf(Part(copy.url)))
            Transport.HLS -> read(copy, http) { at, text -> HlsParts(ManifestLinks()).list(at, text) }
            Transport.DASH -> read(copy, http) { at, text -> DashParts(ManifestLinks()).list(at, text, copy.representationId) }
        }

        private fun read(copy: AddonCopy, http: OkHttpClient, list: (String, String) -> CopyParts): CopyParts {
            http.newCall(request(copy, copy.url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("the playlist answered ${response.code}")
                val source = response.body.source()
                if (source.request(MANIFEST_BYTES + 1)) throw IOException("the playlist is too long")
                val text = source.readUtf8().trimStart('\uFEFF', ' ', '\t', '\r', '\n')
                try {
                    // Its last hop: what the names inside are relative to.
                    return list(response.request.url.toString(), text)
                } catch (e: ManifestRefused) {
                    throw IOException("the playlist can't be used: ${e.why}")
                } catch (e: Exception) {
                    // Not even XML any more, say. The parser's own message can hold a piece of it.
                    throw IOException("the playlist can't be read")
                }
            }
        }

        /** [url] belongs to [copy]; its sign-in goes only to the host it was made for. */
        fun request(copy: AddonCopy, url: String, from: Long = 0, length: Long? = null): Request.Builder {
            val request = Request.Builder().url(url)
            val home = Request.Builder().url(copy.url).build().url
            copy.requestHeaders.forEach { (name, value) ->
                if (request.build().url.host == home.host || !name.equals("Authorization", ignoreCase = true)) request.header(name, value)
            }
            if (from > 0 || length != null) request.header("Range", "bytes=$from-${length?.let { from + it - 1 } ?: ""}")
            return request
        }
    }
}
