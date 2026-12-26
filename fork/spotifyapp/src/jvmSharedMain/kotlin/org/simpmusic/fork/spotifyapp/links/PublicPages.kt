/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.links

import com.maxrave.ktorext.getEngine
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import org.simpmusic.fork.spotifyapp.LinkKind
import org.simpmusic.fork.spotifyapp.MusicLink
import org.simpmusic.fork.spotifyapp.readMusicLink
import java.net.URI

internal class Answer(val status: Int, val location: String? = null, val body: String = "") {
    val isRedirect: Boolean get() = status in 300..399
}

/** Sends one request, without cookies or anything about the user, and reads at most [mostBytes]. */
internal class PublicWeb(private val mostBytes: Int = MOST_BYTES) {
    private val http by lazy {
        // The app's own engine, for the proxy, Secure DNS and "Downloaded music only"
        HttpClient(getEngine()) {
            expectSuccess = false
            followRedirects = false // PublicPages looks at each one first
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                requestTimeoutMillis = 30_000
            }
        }
    }

    suspend fun ask(address: String): Answer = http
        .prepareGet(address) {
            header(HttpHeaders.UserAgent, USER_AGENT)
            header(HttpHeaders.AcceptLanguage, "en")
        }.execute { response ->
            val body = if (response.status.isSuccess()) response.bodyAsChannel().readRemaining(mostBytes + 1L).readByteArray() else ByteArray(0)
            check(body.size <= mostBytes) { "The page is too long" }
            Answer(response.status.value, response.headers[HttpHeaders.Location], body.decodeToString())
        }

    private companion object {
        const val MOST_BYTES = 6 * 1024 * 1024

        /** Apple and Spotify give other pages to programs they don't know. */
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"
    }
}

/** Reads Spotify's and Apple's public pages, and never goes anywhere else, whatever a redirect says. */
internal class PublicPages(private val ask: suspend (address: String) -> Answer) {
    /** Null when there is no such page. */
    suspend fun read(address: String): String? {
        var at = address
        repeat(MOST_REQUESTS) {
            val answer = ask(checked(at))
            when {
                answer.status in 200..299 -> return answer.body
                answer.status == 404 || answer.status == 410 -> return null
                answer.isRedirect -> at = next(at, answer)
                else -> error("The page answered ${answer.status}")
            }
        }
        error("Too many redirects")
    }

    /** Where a short link leads. Null when it leads nowhere. */
    suspend fun follow(link: MusicLink): MusicLink? {
        var at = link.address
        repeat(MOST_REQUESTS) {
            val answer = ask(checked(at))
            if (!answer.isRedirect) return null
            at = next(at, answer)
            readMusicLink(at)?.takeIf { it.kind != LinkKind.Short }?.let { return it }
        }
        return null
    }

    private fun next(from: String, answer: Answer): String {
        val location = checkNotNull(answer.location) { "A redirect to nowhere" }
        return URI(from).resolve(location).toString()
    }

    private fun checked(address: String): String {
        val uri = URI(address)
        check(uri.scheme == "https" && uri.rawAuthority?.lowercase() in Hosts) { "A redirect to another site" }
        return address
    }

    private companion object {
        const val MOST_REQUESTS = 5
        val Hosts = setOf("open.spotify.com", "spotify.link", "spoti.fi", "music.apple.com", "itunes.apple.com")
    }
}
