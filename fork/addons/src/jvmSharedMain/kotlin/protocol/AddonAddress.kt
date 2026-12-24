/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.protocol

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.simpmusic.fork.addons.net.AddonFailure

/** An addon's address as a user pastes it, and the addresses asked under it (rulebook §2). */
object AddonAddress {
    private val JSON_FILE = Regex("""/[^/]*\.json$""", RegexOption.IGNORE_CASE)

    /** Trimmed, its path without a closing `/` or a `*.json` file; key segments and a query, which may hold the key, stay. */
    fun baseOf(pasted: String): String {
        val given = (ShareCode.decode(pasted) ?: pasted).trim()
        val path = given.substringBefore('?')
        return path.trimEnd('/').replace(JSON_FILE, "").trimEnd('/') + given.drop(path.length)
    }

    /** The same addon: scheme and host in any case, the path and the query exactly (they may hold the key). */
    fun same(a: String, b: String): Boolean {
        val x = baseOf(a).toHttpUrlOrNull() ?: return false
        val y = baseOf(b).toHttpUrlOrNull() ?: return false
        return x.scheme == y.scheme && x.host == y.host && x.port == y.port && x.encodedPath == y.encodedPath &&
            x.encodedQuery == y.encodedQuery
    }

    /** `{base}/{segments}?{params}`, the base's own query first. A row id is one segment, whatever characters it holds. */
    internal fun endpoint(base: String, segments: List<String>, params: List<Pair<String, String>>): String {
        val url = base.toHttpUrlOrNull()?.newBuilder() ?: throw AddonFailure.error("not a usable address")
        segments.forEach { url.addPathSegment(it) }
        params.forEach { (key, value) -> url.addQueryParameter(key, value) }
        return url.build().toString()
    }
}
