/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.webdav

import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.simpmusic.fork.sources.files.FileTree
import org.simpmusic.fork.sources.files.TreeEntry
import org.simpmusic.fork.sources.http.Web
import org.simpmusic.fork.sources.http.WebReader
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.RangeReader
import java.time.DateTimeException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * A folder on a WebDAV server, such as Nextcloud's `/remote.php/dav/files/<name>/Music`.
 *
 * Every address is built from [base], never taken from an answer, so the login only ever goes to the
 * server it is for. [username] blank means none.
 */
internal class WebDavTree(private val base: HttpUrl, username: String, password: String, http: OkHttpClient) : FileTree {
    private val web = Web(http)
    private val headers: Map<String, String> =
        if (username.isBlank()) emptyMap() else mapOf("Authorization" to Credentials.basic(username, password, Charsets.UTF_8))

    /** One level at a time: many servers refuse to list everything below a folder at once. */
    override fun list(folder: String): List<TreeEntry> {
        val request = request(folder, isFolder = true).method("PROPFIND", PROPERTIES).header("Depth", "1").build()
        val answer = web.text(request)
        return parseMultistatus(answer).mapNotNull { entry ->
            val path = pathOf(entry.href) ?: return@mapNotNull null
            // The folder itself is part of the answer.
            if (path == folder || path.isEmpty()) null else TreeEntry(path, entry.isFolder, entry.size, epochMs(entry.modified), entry.etag)
        }
    }

    override fun open(path: String): RangeReader = WebReader(web, request(path).build())

    override fun location(path: String, cacheKey: String) = MediaLocation.Http(address(path).toString(), headers, cacheKey)

    /**
     * The path below [base] that [href] means; null when it is somewhere else. Servers write whole
     * addresses or only the path, and one behind a proxy may name itself wrongly, so only the path counts.
     */
    internal fun pathOf(href: String): String? {
        val segments = base.resolve(href)?.pathSegments.orEmpty().filter { it.isNotEmpty() }
        val top = base.pathSegments.filter { it.isNotEmpty() }
        if (segments.size < top.size || segments.subList(0, top.size) != top) return null
        val inside = segments.drop(top.size)
        return if (inside.any { '/' in it }) null else inside.joinToString("/")
    }

    private fun address(path: String, isFolder: Boolean = false): HttpUrl {
        val url = base.newBuilder()
        // The base ends with an empty segment, for its slash; the first one added takes its place.
        path.split('/').filter { it.isNotEmpty() }.forEach(url::addPathSegment)
        if (isFolder && path.isNotEmpty()) url.addPathSegment("")
        return url.build()
    }

    private fun request(path: String, isFolder: Boolean = false): Request.Builder =
        Request.Builder().url(address(path, isFolder)).apply { headers.forEach { (name, value) -> header(name, value) } }

    private fun epochMs(date: String?): Long? = try {
        date?.let { ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
    } catch (_: DateTimeException) {
        null
    }

    private companion object {
        val PROPERTIES = (
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop>""" +
                "<d:resourcetype/><d:getcontentlength/><d:getlastmodified/><d:getetag/></d:prop></d:propfind>"
        ).toRequestBody("application/xml; charset=utf-8".toMediaType())
    }
}
