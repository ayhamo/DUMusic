/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.resolver

import com.maxrave.common.ITAG
import com.maxrave.domain.fork.ForkStream
import com.maxrave.domain.fork.ForkStreamRequest
import com.maxrave.domain.fork.ForkStreamSource
import com.maxrave.ktorext.getEngine
import com.maxrave.logger.Logger
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeLogLevel
import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.PoTokenResult
import com.metrolist.innertubex.extraction.TokenProvider
import com.metrolist.innertubex.extraction.TokenProviderCapabilities
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.extraction.generateClientPlaybackNonce
import com.metrolist.innertubex.models.YouTubeLocale
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json

/**
 * YouTube audio through InnerTubeX: ask, read past the first megabyte, and ask the next client when that is refused.
 *
 * It has no PoToken, so InnerTubeX leaves out the clients that need one.
 */
object InnerTubeXSource : ForkStreamSource {
    private const val TAG = "ForkResolver"

    private val http by lazy {
        // The app's own engine: proxy, Secure DNS and "Downloaded music only" apply here too.
        HttpClient(getEngine()) {
            install(ContentNegotiation) {
                json(
                    Json {
                        ignoreUnknownKeys = true
                        explicitNulls = false
                        encodeDefaults = true
                    },
                )
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 10_000
                connectTimeoutMillis = 6_000
                socketTimeoutMillis = 8_000
            }
            expectSuccess = false
        }
    }

    private val files = ResolverFiles()

    private val logger =
        InnerTubeLogger { event ->
            when (event.level) {
                InnerTubeLogLevel.DEBUG -> Unit
                InnerTubeLogLevel.INFO -> Logger.d(TAG, "${event.tag}: ${event.message}")
                else -> Logger.w(TAG, "${event.tag}: ${event.message}")
            }
        }

    private val config =
        object : PlayerConfigRepository {
            override val enabled = true
            override val sourceUrl = PLAYER_CONFIG_URL
            override val defaultSourceUrl = PLAYER_CONFIG_URL
            override var cachedJson by files.text("config.json")
            override var cachedSourceUrl by files.text("config.source")
            override var cachedEtag by files.text("config.etag")
            private var cachedAt by files.text("config.time")
            override var cachedAtMs: Long
                get() = cachedAt.toLongOrNull() ?: 0L
                set(value) {
                    cachedAt = value.toString()
                }
        }

    private object NoTokens : TokenProvider {
        override val capabilities = TokenProviderCapabilities(providers = emptySet(), usesWebView = false)

        override suspend fun getPoToken(
            videoId: String,
            visitorData: String,
            cookie: String?,
        ): PoTokenResult? = null

        override suspend fun close() = Unit
    }

    private val innerTube by lazy { InnerTube(http, logger = logger) }
    private val remote by lazy { RemotePlayerConfigStore(http, config, logger) }
    private val cipher by lazy { YouTubeCipherService(http, remote, logger) }
    private var playerCacheSet = false
    private val extractor by lazy {
        InnerTubeExtractor(
            configParser = YtConfigParserImpl(http, innerTube, remote, logger),
            cipherService = cipher,
            innerTube = innerTube,
            tokenProvider = NoTokens,
            logger = logger,
        )
    }

    /** The session sits on the shared [innerTube], so one song is resolved at a time. */
    private val oneAtATime = Mutex()

    override suspend fun find(request: ForkStreamRequest): ForkStream? =
        withTimeoutOrNull(TOTAL_MS) {
            oneAtATime.withLock {
                files.dir = request.cacheDir
                if (!playerCacheSet) {
                    cipher.setPreprocessedPlayerCache(files::readPlayer, files::writePlayer)
                    playerCacheSet = true
                }
                innerTube.cookie = request.cookie?.takeIf { it.isNotBlank() }
                innerTube.visitorData = request.visitorData
                innerTube.locale = YouTubeLocale(gl = request.gl, hl = request.hl)
                search(request)
            }
        }

    private suspend fun search(request: ForkStreamRequest): ForkStream? {
        val skip = request.skipClients.toMutableSet()
        repeat(ATTEMPTS) { attempt ->
            // InnerTubeX's own order first. visionOS by name second: it needs no account and no
            // cipher, and InnerTubeX keeps it back for some songs it can play.
            val named = VISIONOS.takeIf { attempt == 1 && skip.none { it.startsWith(VISIONOS) } }
            val found = ask(request, skip, named) ?: if (attempt == 0) return@repeat else return null
            val itag = queryOf(found.audioUrl, "itag")?.toIntOrNull()
            // A live broadcast's link is a window of a few seconds; SimpMusic plays those over HLS.
            val live = queryOf(found.audioUrl, "live") == "1"
            if (itag != null && !live && serves(found.audioUrl)) {
                Logger.i(TAG, "${request.videoId}: itag $itag from ${found.profileId}")
                return ForkStream(
                    client = found.profileId,
                    url = found.audioUrl,
                    itag = itag,
                    mimeType =
                        listOfNotNull(found.mimeType, found.codecs?.takeIf { it.isNotBlank() }?.let { "codecs=\"$it\"" })
                            .joinToString("; "),
                    bitrate = found.bitrate ?: 0,
                    loudnessDb = found.loudnessDb,
                    expiresAtSeconds = found.expiresAt?.epochSeconds,
                )
            }
            Logger.w(TAG, "${request.videoId}: ${found.profileId} gave a link that does not serve")
            skip += found.profileId
        }
        return null
    }

    private suspend fun ask(
        request: ForkStreamRequest,
        skip: Set<String>,
        client: String?,
    ): ExtractedStream? =
        try {
            extractor
                .extract(
                    videoId = request.videoId,
                    hints =
                        ContentHints(playbackClientOverrideId = client)
                            .withPremium(ITAG.highQualityTwinOf(request.itag) != null && innerTube.cookie != null)
                            .withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = true),
                    excludedClients = skip,
                    audioQuality = qualityFor(request.itag),
                    clientPlaybackNonce = generateClientPlaybackNonce(),
                )?.takeIf { it.sabrBootstrap == null }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "${request.videoId}: ${forLog(e)}")
            null
        }

    /**
     * Whether [url] serves bytes past its first megabyte. Some clients' links stop there with a 403,
     * about a minute into the song, and look fine until then. InnerTubeX checks this for SABR only,
     * which we don't use. Asked without that client's headers, because the players send none.
     */
    private suspend fun serves(url: String): Boolean =
        try {
            val length = queryOf(url, "clen")?.toLongOrNull()
            val start = probeStart(length)
            http
                .prepareGet(url) { header(HttpHeaders.Range, "bytes=$start-${length?.minus(1) ?: ""}") }
                .execute { response ->
                    response.status.value in 200..299 &&
                        response.headers[HttpHeaders.ContentType]?.startsWith("audio/") == true &&
                        response
                            .bodyAsChannel()
                            .readRemaining(PROBE_BYTES)
                            .readByteArray()
                            .size
                            .toLong() == PROBE_BYTES
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "probe: ${forLog(e)}")
            false
        }

    private const val PLAYER_CONFIG_URL =
        "https://raw.githubusercontent.com/ZemerTeam/zemer-cipher/master/library/src/main/assets/player_configs.json"
    private const val VISIONOS = "VISIONOS_0_1"
    private const val ATTEMPTS = 3
    private const val TOTAL_MS = 10_000L
}

/** Only the kind of failure: Ktor's messages carry the whole address, and a song's address names the user's IP. */
internal fun forLog(e: Throwable): String = generateSequence(e) { it.cause }.take(4).joinToString(" < ") { it::class.simpleName.orEmpty() }

internal const val PROBE_BYTES = 16L * 1024
private const val CUT_OFF_BYTES = 1024L * 1024

/** Past the megabyte some links stop at, or the beginning of a file too short for that. */
internal fun probeStart(length: Long?): Long = if (length != null && length > CUT_OFF_BYTES + PROBE_BYTES) CUT_OFF_BYTES else 0

internal fun qualityFor(itag: Int): AudioQuality =
    when (itag) {
        ITAG.AUDIO_OPUS_LOW -> AudioQuality.LOW
        ITAG.AUDIO_OPUS_HIGH, ITAG.AUDIO_AAC_HIGH -> AudioQuality.HIGH
        else -> AudioQuality.AUTO
    }

internal fun queryOf(
    url: String,
    name: String,
): String? =
    url
        .substringAfter('?', "")
        .split('&')
        .firstOrNull { it.startsWith("$name=") }
        ?.substringAfter('=')
