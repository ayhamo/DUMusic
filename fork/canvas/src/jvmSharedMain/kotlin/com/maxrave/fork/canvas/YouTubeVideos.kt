/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A video-only stream that can be read in pieces. */
internal class LoopStream(
    val url: String,
    val height: Int,
    val headerEnd: Long,
    val indexStart: Long,
    val indexEnd: Long,
)

/** YouTube's answer about one video. */
internal class VideoAnswer(
    val title: String?,
    val status: String?,
    val reason: String,
    val isPrivate: Boolean,
    val isLive: Boolean,
    val isLiveContent: Boolean,
    val lengthSec: Double,
    val storyboard: String?,
    private val streams: List<LoopStream>,
) {
    /** The tallest stream up to [height], else the smallest above it. */
    fun stream(height: Int): LoopStream? = streams.filter { it.height <= height }.maxByOrNull { it.height } ?: streams.minByOrNull { it.height }
}

/** A video, and the start of its [stream] with the index: null when there is nothing to loop. */
internal class OpenedVideo(
    val video: VideoAnswer,
    val stream: LoopStream?,
    val head: ByteArray?,
)

internal class HttpFailure(
    val code: Int,
) : IOException("HTTP $code")

/**
 * The few things the loop search asks YouTube, all signed out. The visionOS app is asked for streams because its links
 * work as they come. Calls block; a request that fails throws.
 */
internal class YouTubeVideos(
    client: OkHttpClient,
) {
    private val client =
        client
            .newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build()

    @Volatile
    private var visitor: String? = null

    fun search(query: String): List<VideoHit> {
        val answer =
            ask("https://music.youtube.com", "search", MUSIC) {
                put("query", query)
                put("params", ONLY_VIDEOS)
            }
        return answer.all("musicResponsiveListItemRenderer").mapNotNull(::hit)
    }

    /** YouTube Music's word for a video, or null when it doesn't say. */
    fun type(videoId: String): String? =
        ask("https://music.youtube.com", "player", MUSIC) { put("videoId", videoId) }.at("videoDetails").text("musicVideoType")

    /** The "Most replayed" curve, or null for a video without one. */
    fun mostReplayed(videoId: String): List<HeatMarker>? =
        heatMarkers(ask("https://www.youtube.com", "next", WEB) { put("videoId", videoId) })

    fun video(videoId: String): VideoAnswer {
        val answer = visionPlayer(videoId)
        val details = answer.at("videoDetails")
        val playability = answer.at("playabilityStatus")
        return VideoAnswer(
            title = details.text("title"),
            status = playability.text("status"),
            reason = playability.text("reason").orEmpty(),
            isPrivate = details.text("isPrivate") == "true",
            isLive = details.text("isLive") == "true",
            isLiveContent = details.text("isLiveContent") == "true",
            lengthSec = details.text("lengthSeconds")?.toDoubleOrNull() ?: 0.0,
            storyboard = answer.at("storyboards", "playerStoryboardSpecRenderer").text("spec"),
            streams = (answer.at("streamingData").field("adaptiveFormats") as? JsonArray).orEmpty().mapNotNull(::stream),
        )
    }

    /**
     * The video with links that can be read. About one new visitor id in four has all its links refused, for good, as
     * Prism found out (GPL-3.0): then it is asked again as another visitor, as long as [again] allows it.
     */
    fun open(
        videoId: String,
        height: Int,
        again: () -> Boolean,
    ): OpenedVideo {
        while (true) {
            val video = video(videoId)
            val stream = video.stream(height) ?: return OpenedVideo(video, null, null)
            try {
                return OpenedVideo(video, stream, head(stream))
            } catch (e: HttpFailure) {
                if (e.code != REFUSED || !again()) throw e
                visitor = null
            }
        }
    }

    fun head(stream: LoopStream): ByteArray = part(stream, 0, stream.indexEnd)

    fun picture(url: String): ByteArray = bytes(Request.Builder().url(url).build(), MAX_PICTURE)

    fun part(
        stream: LoopStream,
        from: Long,
        to: Long,
    ): ByteArray {
        if (to < from || to - from >= MAX_PART) throw IOException("a part of ${to - from + 1} bytes")
        return bytes(Request.Builder().url("${stream.url}&range=$from-$to").header("User-Agent", VISION_AGENT).build(), MAX_PART)
    }

    // An H.264 stream of at most 30 frames a second, with the index a part can be found by.
    private fun stream(format: JsonElement): LoopStream? {
        val header = format.at("initRange").text("end")?.toLongOrNull()
        val indexStart = format.at("indexRange").text("start")?.toLongOrNull()
        val indexEnd = format.at("indexRange").text("end")?.toLongOrNull()
        val url = format.text("url")
        val height = format.text("height")?.toIntOrNull()
        val plays = format.text("mimeType").orEmpty().startsWith("video/mp4; codecs=\"avc1") && (format.text("fps")?.toIntOrNull() ?: 30) <= 30
        if (!plays || url == null || height == null || header == null || indexStart == null || indexEnd == null) return null
        return LoopStream(url, height, header, indexStart, indexEnd)
    }

    private fun hit(row: JsonObject): VideoHit? {
        val id = row.at("playlistItemData").text("videoId") ?: return null
        val columns = (row["flexColumns"] as? JsonArray).orEmpty().map { runs(it.at("musicResponsiveListItemFlexColumnRenderer", "text")) }
        if (columns.size < 2) return null
        val fixed = (row["fixedColumns"] as? JsonArray).orEmpty().flatMap { runs(it.at("musicResponsiveListItemFixedColumnRenderer", "text")) }
        val length = (fixed + columns.drop(1).flatten()).map(VideoMatch::lengthOf).firstOrNull { it > 0 } ?: 0
        return VideoHit(id, columns[0].joinToString(""), columns[1].firstOrNull().orEmpty(), length, row.first("musicVideoType"))
    }

    private fun runs(text: JsonElement?): List<String> = (text.field("runs") as? JsonArray).orEmpty().map { it.text("text").orEmpty() }

    private fun visionPlayer(videoId: String): JsonObject {
        fun player() =
            vision("player", visitor ?: newVisitor()) {
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }
        val answer = player()
        val playability = answer.at("playabilityStatus")
        if (playability.text("status") != "LOGIN_REQUIRED" || !playability.text("reason").orEmpty().contains("bot", ignoreCase = true)) return answer
        visitor = null
        return player()
    }

    private fun newVisitor(): String {
        val id = vision("visitor_id", null) {}.at("responseContext").text("visitorData") ?: throw IOException("no visitor id")
        visitor = id
        return id
    }

    private fun ask(
        site: String,
        endpoint: String,
        app: Pair<String, String>,
        body: JsonObjectBuilder.() -> Unit,
    ): JsonObject =
        send(
            Request.Builder().url("$site/youtubei/v1/$endpoint?prettyPrint=false").header("User-Agent", "Mozilla/5.0").header("Origin", site),
            buildJsonObject {
                body()
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", app.first)
                        put("clientVersion", app.second)
                        put("hl", "en")
                        put("gl", "US")
                    }
                }
            },
        )

    private fun vision(
        endpoint: String,
        visitor: String?,
        body: JsonObjectBuilder.() -> Unit,
    ): JsonObject {
        val request =
            Request
                .Builder()
                .url("https://www.youtube.com/youtubei/v1/$endpoint?prettyPrint=false")
                .header("User-Agent", VISION_AGENT)
                .header("X-Goog-Api-Format-Version", "2")
                .header("X-YouTube-Client-Name", "101")
                .header("X-YouTube-Client-Version", VISION_VERSION)
        if (visitor != null) request.header("X-Goog-Visitor-Id", visitor)
        return send(
            request,
            buildJsonObject {
                body()
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "VISIONOS")
                        put("clientVersion", VISION_VERSION)
                        put("clientScreen", "WATCH")
                        put("platform", "MOBILE")
                        put("deviceMake", "Apple")
                        put("deviceModel", "RealityDevice14,1")
                        put("osName", "visionOS")
                        put("osVersion", "25.6.0.23O471")
                        put("hl", "en")
                        put("gl", "US")
                        put("utcOffsetMinutes", 0)
                        if (visitor != null) put("visitorData", visitor)
                    }
                }
            },
        )
    }

    private fun send(
        request: Request.Builder,
        body: JsonObject,
    ): JsonObject {
        val answer = bytes(request.post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build(), MAX_ANSWER)
        return Json.parseToJsonElement(answer.decodeToString()) as? JsonObject ?: throw IOException("not an answer")
    }

    /** Never reads more than [max] bytes: a server that ignores the range would send a whole video. */
    private fun bytes(
        request: Request,
        max: Int,
    ): ByteArray =
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw HttpFailure(response.code)
            val source = response.body.source()
            if (source.request(max + 1L)) throw IOException("more than $max bytes")
            source.readByteArray().also { if (it.isEmpty()) throw IOException("empty answer") }
        }

    companion object {
        private const val REFUSED = 403
        private const val ONLY_VIDEOS = "EgWKAQIQAWoMEA4QChADEAQQCRAF"
        private val MUSIC = "WEB_REMIX" to "1.20251101.01.00"
        private val WEB = "WEB" to "2.20251101.01.00"
        private const val VISION_VERSION = "1.02"
        private const val VISION_AGENT = "com.google.visionos.youtube/$VISION_VERSION(RealityDevice14,1; U; CPU visionOS 25_6_0 like Mac OS X; US)"
        private const val MAX_PICTURE = 1024 * 1024
        private const val MAX_ANSWER = 4 * 1024 * 1024
        private const val MAX_PART = 40 * 1024 * 1024
    }
}
