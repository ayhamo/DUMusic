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
// Written for DUMusic in 2026 with code from SimpMusic.
package com.maxrave.kotlinytmusicscraper

import com.maxrave.common.ITAG
import com.maxrave.domain.fork.ForkStream
import com.maxrave.domain.fork.ForkStreamRequest
import com.maxrave.domain.fork.ForkStreams
import com.maxrave.domain.fork.ForkWays
import com.maxrave.kotlinytmusicscraper.extractor.ExtractSource
import com.maxrave.kotlinytmusicscraper.extractor.audioTrackRank
import com.maxrave.kotlinytmusicscraper.extractor.contentLengthOf
import com.maxrave.kotlinytmusicscraper.models.MediaType
import com.maxrave.kotlinytmusicscraper.models.ResponseContext
import com.maxrave.kotlinytmusicscraper.models.response.PlayerResponse
import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.TimeSource

private const val TAG = "ForkPlayer"

/**
 * Past this many failed clients for one song, SimpMusic's own extractors get their turn. Signed out
 * only visionOS answers, and looking for a second client costs seconds.
 */
internal fun forkClientsPerSong(signedIn: Boolean): Int = if (signedIn) 2 else 1

/**
 * One request for a song's audio that our resolver answers before SimpMusic's extractors.
 *
 * @param itag the quality asked for.
 * @param keepItag whether only that itag will do, because part of the song is already stored in it.
 */
class ForkAsk(
    val itag: Int,
    val keepItag: Boolean,
) {
    internal var asked = false

    /** Our resolver at work since [forkStart]. */
    internal var finding: Deferred<ForkStream?>? = null

    /** Our answer when it is not quite what was asked for: used if SimpMusic finds nothing. */
    internal var spare: ForkStream? = null
}

/** The other low streams: 48 kbps AAC and 50 kbps Opus. */
private val LOW_ITAGS = setOf(139, 249)

/** Set once SimpMusic, asked as this account, had no 256 kbps audio either: no Premium. */
@Volatile
private var accountWithoutHigh: String? = null

/**
 * Whether a stream of [got] is what a listener who asked for [asked] should hear. The 256 kbps
 * qualities exist only for Premium accounts ([canHaveHigh]); everyone else gets the medium one.
 * [listed] is the audio YouTube names for the song and this account: some songs have no Opus, and a 256 kbps stream
 * is named only to an account that can play it, so nobody can find what is missing from it.
 */
internal fun forkQualityFits(
    asked: Int,
    got: Int,
    keepItag: Boolean,
    canHaveHigh: Boolean,
    listed: Set<Int> = emptySet(),
): Boolean {
    if (keepItag || got == asked) return got == asked
    if (asked == ITAG.AUDIO_OPUS_LOW && got in LOW_ITAGS) return true
    val twin = ITAG.highQualityTwinOf(asked) ?: return listed.isNotEmpty() && asked !in listed
    val noHigh = !canHaveHigh || (listed.isNotEmpty() && asked !in listed && twin !in listed)
    return got == twin || (noHigh && (got == ITAG.AUDIO_OPUS_MEDIUM || (listed.isNotEmpty() && ITAG.AUDIO_OPUS_MEDIUM !in listed)))
}

/** Whether [url] is in the language asked for. Only dubbed videos have a choice, and name their track. */
internal fun forkLanguageFits(
    url: String,
    preferred: String?,
): Boolean =
    when (audioTrackRank(url, preferred)) {
        0 -> true
        1 -> preferred.isNullOrBlank() || "xtags=" !in url
        else -> false
    }

/** [response] with our link in place of whatever it offered, whether or not YouTube called it playable. */
internal fun forkResponse(
    response: PlayerResponse,
    stream: ForkStream,
    nowSeconds: Long,
): PlayerResponse {
    val length = contentLengthOf(stream.url)
    val listed =
        response.streamingData?.adaptiveFormats.orEmpty().map { format ->
            if (format.itag == stream.itag) {
                format.copy(url = stream.url, contentLength = length ?: format.contentLength)
            } else {
                format.copy(url = null)
            }
        }
    val formats = if (listed.any { it.itag == stream.itag }) listed else listed + stream.asFormat(length)
    // The link itself names YouTube's time, which a wrong device clock would misread.
    val expires = stream.expiresAtSeconds ?: Regex("[?&]expire=(\\d+)").find(stream.url)?.groupValues?.get(1)?.toLongOrNull()
    return response.copy(
        playabilityStatus = PlayerResponse.PlayabilityStatus(status = "OK", reason = null),
        playerConfig = withLoudness(response.playerConfig, stream.loudnessDb),
        streamingData =
            PlayerResponse.StreamingData(
                hlsManifestUrl = null,
                formats = null,
                adaptiveFormats = formats,
                expiresInSeconds =
                    expires?.minus(nowSeconds)?.coerceAtLeast(0)?.toInt()
                        ?: response.streamingData?.expiresInSeconds
                        ?: 0,
            ),
    )
}

/** [config] with our stream's [loudnessDb] where YouTube named none. */
private fun withLoudness(
    config: PlayerResponse.PlayerConfig?,
    loudnessDb: Double?,
): PlayerResponse.PlayerConfig? {
    if (loudnessDb == null || config?.audioConfig?.loudnessDb != null) return config
    return PlayerResponse.PlayerConfig(PlayerResponse.PlayerConfig.AudioConfig(loudnessDb, config?.audioConfig?.perceptualLoudnessDb))
}

private fun ForkStream.asFormat(length: Long?) =
    PlayerResponse.StreamingData.Format(
        itag = itag,
        url = url,
        mimeType = mimeType,
        bitrate = bitrate,
        width = null,
        height = null,
        contentLength = length,
        quality = "",
        fps = null,
        qualityLabel = null,
        averageBitrate = bitrate,
        audioQuality = null,
        approxDurationMs = null,
        audioSampleRate = null,
        audioChannels = null,
        loudnessDb = loudnessDb,
        lastModified = null,
        signatureCipher = null,
    )

/** What [YouTube.player] returns, for a response carrying our link. */
internal fun PlayerResponse.toPlayback(cpn: String?): Triple<String?, PlayerResponse, MediaType> {
    val thumb = videoDetails?.thumbnail?.thumbnails?.firstOrNull()
    return Triple(cpn, this, if (thumb != null && thumb.width == thumb.height) MediaType.Song else MediaType.Video)
}

/** Sets our resolver to work beside YouTube's first answer: it needs nothing from that. [forkRescue] ends it. */
internal suspend fun YouTube.forkStart(
    videoId: String,
    ask: ForkAsk?,
) {
    if (ask == null || ForkStreams.source == null) return
    ask.finding = CoroutineScope(currentCoroutineContext()).async { forkFind(videoId, ask.itag) }
}

/** Our resolver's answer for [ask], or null to go on with SimpMusic's extractors. */
internal suspend fun YouTube.forkPlayer(
    videoId: String,
    response: PlayerResponse,
    ask: ForkAsk?,
    preferredAudioLanguage: String?,
): PlayerResponse? {
    if (ask == null || ForkStreams.source == null) return null
    ask.asked = true
    val finding = ask.finding
    // A search that found nothing is not repeated.
    val stream = (if (finding != null) finding.await() else forkFind(videoId, ask.itag)) ?: return null
    val session = cookie
    val canHaveHigh = !session.isNullOrBlank() && accountWithoutHigh != session
    val listed = response.streamingData?.adaptiveFormats.orEmpty().filter { it.isAudio }.map { it.itag }.toSet()
    if (!forkQualityFits(ask.itag, stream.itag, ask.keepItag, canHaveHigh, listed) || !forkLanguageFits(stream.url, preferredAudioLanguage)) {
        Logger.d(TAG, "$videoId: itag ${stream.itag} from ${stream.client} instead of ${ask.itag}, asking SimpMusic's extractors")
        if (!ask.keepItag) ask.spare = stream
        return null
    }
    return play(videoId, response, stream)
}

/** What our resolver finds. Throws nothing but a cancellation. */
private suspend fun YouTube.forkFind(
    videoId: String,
    itag: Int,
): ForkStream? {
    val source = ForkStreams.source ?: return null
    val failed = ForkWays.benched(videoId).filter { it.startsWith(WAY) }
    val session = cookie
    if (failed.size >= forkClientsPerSong(signedIn = !session.isNullOrBlank())) return null
    val start = TimeSource.Monotonic.markNow()
    val stream =
        try {
            source.find(
                ForkStreamRequest(
                    videoId = videoId,
                    itag = itag,
                    cookie = session,
                    visitorData = visitorData ?: visitorData(),
                    gl = locale.gl,
                    hl = locale.hl,
                    skipClients = failed.map { it.removePrefix(WAY) }.toSet(),
                    cacheDir = cookiePath?.parent?.toString(),
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // InnerTubeX runs YouTube's own player code; whatever breaks in it must not stop SimpMusic's way.
            Logger.w(TAG, "$videoId: ${e::class.simpleName}: ${e.message}")
            null
        }
    if (stream == null) {
        Logger.w(TAG, "$videoId: nothing after ${start.elapsedNow().inWholeMilliseconds} ms, asking SimpMusic's extractors")
    }
    return stream
}

/**
 * The last word on [result]. When everything failed, our spare is played, or our resolver is asked
 * after all if YouTube's first answer never came; only then has every way failed. Whatever our resolver
 * still does, as for a live broadcast, ends here.
 */
internal suspend fun YouTube.forkRescue(
    videoId: String,
    result: Result<Triple<String?, PlayerResponse, MediaType>>,
    ask: ForkAsk?,
    preferredAudioLanguage: String?,
): Result<Triple<String?, PlayerResponse, MediaType>> =
    try {
        rescued(videoId, result, ask, preferredAudioLanguage)
    } finally {
        ask?.finding?.cancel()
    }

private suspend fun YouTube.rescued(
    videoId: String,
    result: Result<Triple<String?, PlayerResponse, MediaType>>,
    ask: ForkAsk?,
    preferredAudioLanguage: String?,
): Result<Triple<String?, PlayerResponse, MediaType>> {
    if (ask == null || result.exceptionOrNull() is CancellationException) return result
    result.getOrNull()?.let { (_, response, _) ->
        val high = setOfNotNull(ask.itag, ITAG.highQualityTwinOf(ask.itag))
        val found = response.streamingData?.adaptiveFormats.orEmpty().filter { !it.url.isNullOrEmpty() }
        if (ask.spare != null && high.size == 2 && found.isNotEmpty() && found.none { it.itag in high }) accountWithoutHigh = cookie
        return result
    }
    val rescued =
        ask.spare?.let { play(videoId, EMPTY_RESPONSE, it) }
            ?: if (ask.asked) null else forkPlayer(videoId, EMPTY_RESPONSE, ask, preferredAudioLanguage)
            ?: ask.spare?.let { play(videoId, EMPTY_RESPONSE, it) }
    if (rescued == null) {
        ForkWays.forget(videoId)
        return result
    }
    return Result.success(rescued.toPlayback(null))
}

private fun play(
    videoId: String,
    response: PlayerResponse,
    stream: ForkStream,
): PlayerResponse {
    ForkWays.served(videoId, WAY + stream.client)
    ExtractSource.record(videoId, "InnerTubeX · ${stream.client}")
    return forkResponse(response, stream, Clock.System.now().epochSeconds)
}

private const val WAY = "innertubex:"

private val EMPTY_RESPONSE =
    PlayerResponse(
        responseContext = ResponseContext(serviceTrackingParams = null),
        playabilityStatus = PlayerResponse.PlayabilityStatus(status = "OK", reason = null),
        playerConfig = null,
        streamingData = null,
        videoDetails = null,
        playbackTracking = null,
        captions = null,
    )
