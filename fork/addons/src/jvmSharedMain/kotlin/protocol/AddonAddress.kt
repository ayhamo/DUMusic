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

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.simpmusic.fork.addons.net.AddonFailure

/** An addon's address as a user pastes it, and the addresses asked under it (rulebook §2). */
object AddonAddress {
    private val JSON_FILE = Regex("""/[^/]*\.json$""", RegexOption.IGNORE_CASE)

    /** Trimmed, without a closing `/` or a `*.json` file; key segments in the path stay. */
    fun baseOf(pasted: String): String =
        (ShareCode.decode(pasted) ?: pasted).trim().trimEnd('/').replace(JSON_FILE, "").trimEnd('/')

    /** The same addon: scheme and host in any case, the path exactly (it may hold the key). */
    fun same(a: String, b: String): Boolean {
        val x = baseOf(a).toHttpUrlOrNull() ?: return false
        val y = baseOf(b).toHttpUrlOrNull() ?: return false
        return x.scheme == y.scheme && x.host == y.host && x.port == y.port && x.encodedPath == y.encodedPath
    }

    /** `{base}/{segments}?{params}`. A row id is one segment, whatever characters it holds. */
    internal fun endpoint(base: String, segments: List<String>, params: List<Pair<String, String>>): String {
        val url = base.toHttpUrlOrNull()?.newBuilder() ?: throw AddonFailure.error("not a usable address")
        segments.forEach { url.addPathSegment(it) }
        params.forEach { (key, value) -> url.addQueryParameter(key, value) }
        return url.build().toString()
    }
}
