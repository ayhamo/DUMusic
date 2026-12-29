/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

import com.maxrave.ktorext.crypto.Hmac
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** A song as Musixmatch lists it. */
@Serializable
internal data class MusixmatchTrack(
    @SerialName("track_id") val id: Long,
    @SerialName("track_name") val title: String = "",
    @SerialName("artist_name") val artist: String = "",
    @SerialName("track_length") val durationSeconds: Int? = null,
    @SerialName("has_subtitles") val hasLineTimes: Int = 0,
    @SerialName("has_richsync") val hasWordTimes: Int = 0,
)

/**
 * Musixmatch without an account: requests are signed with the key of Musixmatch's own web
 * page and carry the anonymous token its API hands out. Both change now and then, and are fetched again when refused,
 * but not more often than every [RENEW_EVERY_MS].
 */
internal class Musixmatch(
    private val fetch: suspend (url: String, headers: Map<String, String>) -> String,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private class Access(
        val signer: Hmac,
        val token: String,
    )

    private val mutex = Mutex()
    private var access: Access? = null

    /** When Musixmatch last answered a request for a token. Read and written under [mutex]. */
    private var renewedAt: Long? = null

    suspend fun search(
        title: String,
        artist: String,
    ): List<MusixmatchTrack> {
        val body =
            ask(
                "track.search",
                "q_track" to title,
                "q_artist" to artist,
                "f_has_lyrics" to "1",
                "s_track_rating" to "desc",
                "quorum_factor" to "1",
                "page_size" to "10",
                "page" to "1",
            ) ?: return emptyList()
        return musixmatchJson.decodeFromJsonElement<TrackList>(body).tracks.map { it.track }
    }

    /** The words with their times, as [parseMusixmatchWords] reads them. */
    suspend fun words(trackId: Long): String? =
        ask("track.richsync.get", "track_id" to trackId.toString())
            ?.let { musixmatchJson.decodeFromJsonElement<RichSyncBody>(it) }
            ?.richSync
            ?.body

    /** The lines with their times, as [parseMusixmatchLines] reads them. */
    suspend fun lines(trackId: Long): String? =
        ask("track.subtitle.get", "track_id" to trackId.toString(), "subtitle_format" to "mxm")
            ?.let { musixmatchJson.decodeFromJsonElement<SubtitleBody>(it) }
            ?.subtitle
            ?.body

    /** Null when Musixmatch has nothing. */
    private suspend fun ask(
        method: String,
        vararg parameters: Pair<String, String>,
    ): JsonObject? {
        val used = access()
        var answer = send(used, method, parameters)
        if (answer.header.status in REFUSED) {
            mutex.withLock {
                if (access === used) {
                    // Asked for again at every refusal, a new token keeps Musixmatch's limit alive.
                    check(mayRenew()) { "Musixmatch answered ${answer.header.status}" }
                    access = null
                }
            }
            answer = send(access(), method, parameters)
        }
        return when (val status = answer.header.status) {
            200 -> answer.body as? JsonObject
            404 -> null
            else -> throw IllegalStateException("Musixmatch answered $status")
        }
    }

    private suspend fun send(
        access: Access,
        method: String,
        parameters: Array<out Pair<String, String>>,
    ): Message = send(access.signer, method, *parameters, "usertoken" to access.token)

    private suspend fun send(
        signer: Hmac,
        method: String,
        vararg parameters: Pair<String, String>,
    ): Message = read(fetchSigned(signer, method, *parameters))

    private fun read(answer: String): Message = musixmatchJson.decodeFromString<Envelope>(answer).message

    private suspend fun fetchSigned(
        signer: Hmac,
        method: String,
        vararg parameters: Pair<String, String>,
    ): String {
        val query =
            (listOf("app_id" to APP_ID, "format" to "json") + parameters).joinToString("&") { (name, value) ->
                "$name=${value.encodeURLParameter(spaceToPlus = true)}"
            }
        val url = "$API/$method?$query"
        val signature = signer.generateHmac(url + today()).encodeURLParameter()
        return fetch("$url&signature=$signature&signature_protocol=sha256", BROWSER)
    }

    private fun mayRenew(): Boolean = renewedAt?.let { now() - it !in 0 until RENEW_EVERY_MS } ?: true

    private suspend fun access(): Access =
        mutex.withLock {
            access ?: run {
                check(mayRenew()) { "Musixmatch gave no token, asked again later" }
                val signer = Hmac("HmacSHA256", signingKey())
                val text = fetchSigned(signer, "token.get", "guid" to newGuid())
                // Only an answer counts: without a connection, or when the song was skipped, the next song may ask.
                renewedAt = now()
                val answer = read(text)
                val token = (answer.body as? JsonObject)?.let { musixmatchJson.decodeFromJsonElement<TokenBody>(it) }?.token
                check(!token.isNullOrEmpty()) { "Musixmatch gave no token (${answer.header.status})" }
                Access(signer, token).also { access = it }
            }
        }

    private suspend fun signingKey(): String =
        try {
            val page = fetch("$SITE/search", BROWSER_PAGE)
            val script = APP_SCRIPT.find(page)?.groupValues?.get(1)?.let { if (it.startsWith("/")) SITE + it else it }
            script
                ?.takeIf { it.startsWith("https://") }
                ?.let { signingKeyIn(fetch(it, BROWSER_PAGE)) }
                ?: LAST_KNOWN_KEY
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            LAST_KNOWN_KEY
        }

    @OptIn(ExperimentalUuidApi::class)
    private fun newGuid(): String = Uuid.random().toString()

    private fun today(): String =
        Clock.System
            .now()
            .toLocalDateTime(TimeZone.UTC)
            .date
            .toString()
            .replace("-", "")

    @Serializable
    private class Envelope(
        val message: Message,
    )

    /** [body] is an empty list instead of an object when there is nothing. */
    @Serializable
    private class Message(
        val header: Header,
        val body: JsonElement = JsonNull,
    )

    @Serializable
    private class Header(
        @SerialName("status_code") val status: Int = 0,
    )

    @Serializable
    private class TokenBody(
        @SerialName("user_token") val token: String? = null,
    )

    @Serializable
    private class TrackList(
        @SerialName("track_list") val tracks: List<TrackRow> = emptyList(),
    )

    @Serializable
    private class TrackRow(
        val track: MusixmatchTrack,
    )

    @Serializable
    private class RichSyncBody(
        @SerialName("richsync") val richSync: RichSync? = null,
    )

    @Serializable
    private class RichSync(
        @SerialName("richsync_body") val body: String? = null,
    )

    @Serializable
    private class SubtitleBody(
        val subtitle: Subtitle? = null,
    )

    @Serializable
    private class Subtitle(
        @SerialName("subtitle_body") val body: String? = null,
    )

    private companion object {
        const val API = "https://apic.musixmatch.com/ws/1.1"
        const val SITE = "https://www.musixmatch.com"
        const val APP_ID = "mobile-app-v1.0"

        /** The key the web page used when this was written, for when the page cannot be read. Not an account's. */
        const val LAST_KNOWN_KEY = "f09016176ba43a1cfd1031fbd6b3d26c"
        val REFUSED = setOf(401, 402)
        const val RENEW_EVERY_MS = 600_000L
        val BROWSER =
            mapOf(
                "User-Agent" to
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                "Accept-Language" to "en-US,en;q=0.9",
            )
        val BROWSER_PAGE = BROWSER + ("Cookie" to "mxm_bab=AB")
        val APP_SCRIPT = Regex("""src=["']([^"']*/_next/static/chunks/pages/_app-[^"']+\.js)["']""", RegexOption.IGNORE_CASE)
    }
}

internal val musixmatchJson =
    Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

private val ENCODED_KEY = Regex("""from\(\s*["']([^"']+)["']\s*\.split""")

/** The page's script holds the key as Base64 written backwards. */
internal fun signingKeyIn(script: String): String? =
    ENCODED_KEY
        .find(script)
        ?.groupValues
        ?.get(1)
        ?.let { encoded -> runCatching { Base64.decode(encoded.reversed()).decodeToString() }.getOrNull() }
        ?.takeIf { it.isNotBlank() }
