/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.fork.canvas.BestPart
import com.maxrave.fork.canvas.CanvasSettings
import com.maxrave.fork.canvas.CanvasSource
import com.maxrave.fork.canvas.videoRows
import com.maxrave.simpmusic.server.bridge.fork.CanvasBridge
import com.maxrave.simpmusic.server.http.HttpFailure
import com.maxrave.simpmusic.server.http.decodeBody
import com.maxrave.simpmusic.server.http.listId
import com.maxrave.simpmusic.server.http.postCommand
import com.maxrave.simpmusic.server.http.respondJson
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receiveText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

/** [hasOther]: one was found besides the listener's own. [markAt] is its place on the seek bar, from 0 to 1; the button shows until [buttonUntilMs]. */
@Serializable
internal data class BestPartDto(val startMs: Long, val own: Boolean, val hasOther: Boolean, val markAt: Float?, val buttonUntilMs: Long)

/** [hasSources]: a song can have a canvas. [bestParts]: the button to the best part is on. */
@Serializable
internal data class PlayingCanvasDto(val hasSources: Boolean, val bestParts: Boolean, val part: BestPartDto?)

@Serializable
internal data class SongCanvasSourceDto(val id: String, val on: Boolean, val showing: Boolean)

/** [parts] are the starts of the loops to choose from; [part] and [video] are those of the one that shows. */
@Serializable
internal data class SongCanvasDto(
    val sources: List<SongCanvasSourceDto>,
    val parts: List<Long>,
    val part: Long?,
    val video: String?,
    val canPickVideo: Boolean,
    val canReject: Boolean,
    val canReset: Boolean,
)

@Serializable
internal data class CanvasVideoDto(val id: String, val title: String, val channel: String, val seconds: Long)

@Serializable
internal data class CanvasSettingsDto(val order: List<String>, val limitMb: Int, val limitsMb: List<Int>, val loopsBytes: Long)

@Serializable
internal data class CanvasSongDto(val videoId: String)

@Serializable
internal data class CanvasSwitchDto(val videoId: String, val source: String, val on: Boolean)

@Serializable
internal data class CanvasPartDto(val videoId: String, val startMs: Long)

@Serializable
internal data class CanvasPickDto(val videoId: String, val video: String)

@Serializable
internal data class CanvasPickedDto(val makesLoop: Boolean)

@Serializable
internal data class CanvasOrderDto(val order: List<String>)

@Serializable
internal data class CanvasLimitDto(val megabytes: Int)

/** [durationMs] is the length the seek bar has now. */
internal fun Route.canvasRoutes(canvas: CanvasBridge, durationMs: () -> Long) {
    get("/fork/canvas/playing") {
        val part = canvas.part(call.listId())
        call.respondJson(
            PlayingCanvasDto(
                hasSources = canvas.settings.sourcesOn().isNotEmpty(),
                bestParts = canvas.settings.bestPart.first(),
                part =
                    part?.let {
                        BestPartDto(it.startMs, it.own, it.hasOther, BestPart.markAt(it.startMs, durationMs()), BestPart.buttonUntilMs(it.startMs, it.knownAtMs))
                    },
            ),
        )
    }
    postCommand("/fork/canvas/best-part") { body ->
        val part = body.decodeBody<CanvasPartDto>()
        canvas.saveBestPart(part.videoId, part.startMs.coerceAtLeast(0))
    }
    postCommand("/fork/canvas/best-part/forget") { body -> canvas.forgetBestPart(body.decodeBody<CanvasSongDto>().videoId) }

    get("/fork/canvas/song") {
        val songId = call.listId()
        call.respondJson(songCanvas(canvas, songId))
    }
    postCommand("/fork/canvas/song/source") { body ->
        val change = body.decodeBody<CanvasSwitchDto>()
        canvas.switchSource(change.videoId, source(change.source), change.on)
    }
    postCommand("/fork/canvas/song/part") { body ->
        val change = body.decodeBody<CanvasPartDto>()
        canvas.pickPart(change.videoId, change.startMs)
    }
    postCommand("/fork/canvas/song/reject") { body -> canvas.reject(body.decodeBody<CanvasSongDto>().videoId) }
    postCommand("/fork/canvas/song/reset") { body -> canvas.reset(body.decodeBody<CanvasSongDto>().videoId) }
    get("/fork/canvas/song/videos") {
        val videos = asking { canvas.videos(call.listId()) }
        call.respondJson(videos.map { CanvasVideoDto(it.id, it.title, it.channel, it.lengthSec) })
    }
    post("/fork/canvas/song/video") {
        val pick = call.receiveText().decodeBody<CanvasPickDto>()
        call.respondJson(CanvasPickedDto(asking { canvas.pickVideo(pick.videoId, pick.video) }))
    }

    get("/fork/canvas/settings") {
        call.respondJson(
            CanvasSettingsDto(
                order = canvas.settings.order.first().map { it.id },
                limitMb = canvas.settings.limitMb.first(),
                limitsMb = CanvasSettings.LIMITS_MB,
                loopsBytes = canvas.loopsSize(),
            ),
        )
    }
    postCommand("/fork/canvas/settings/order") { body -> canvas.settings.setOrder(body.decodeBody<CanvasOrderDto>().order.map(::source)) }
    postCommand("/fork/canvas/settings/limit") { body ->
        val limit = body.decodeBody<CanvasLimitDto>().megabytes
        if (limit !in CanvasSettings.LIMITS_MB) throw HttpFailure(HttpStatusCode.BadRequest, "Unknown limit")
        canvas.setLimitMb(limit)
    }
    postCommand("/fork/canvas/settings/clear") { canvas.clearLoops() }
}

private suspend fun songCanvas(canvas: CanvasBridge, songId: String): SongCanvasDto {
    val on = canvas.settings.sourcesOn()
    val choice = canvas.settings.choice(songId)
    val shown = canvas.shown(songId)
    val loop = shown?.loop
    val rows =
        videoRows(
            videosOn = CanvasSource.MUSIC_VIDEO in on,
            isSong = true,
            hasLoop = loop != null,
            off = CanvasSource.MUSIC_VIDEO in choice.off,
            showing = loop != null,
        )
    return SongCanvasDto(
        sources = CanvasSource.entries.filter { it in on }.map { SongCanvasSourceDto(it.id, it !in choice.off, it == shown?.source) },
        parts = loop?.takeIf { rows.pickPart && it.others.isNotEmpty() }?.let { (it.others + it.startMs).sorted() }.orEmpty(),
        part = loop?.startMs,
        video = loop?.videoId,
        canPickVideo = rows.pickVideo,
        canReject = rows.notThisVideo,
        canReset = !choice.isDefault,
    )
}

private fun source(id: String) = CanvasSource.of(id) ?: throw HttpFailure(HttpStatusCode.BadRequest, "Unknown source")

/** Null answers come from a song that no longer plays, other failures from YouTube. */
private suspend fun <T : Any> asking(ask: suspend () -> T?): T =
    try {
        ask() ?: throw HttpFailure(HttpStatusCode.NotFound, "The song no longer plays")
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpFailure) {
        throw e
    } catch (e: Exception) {
        throw HttpFailure(HttpStatusCode.BadGateway, e.message ?: "Upstream request failed")
    }
