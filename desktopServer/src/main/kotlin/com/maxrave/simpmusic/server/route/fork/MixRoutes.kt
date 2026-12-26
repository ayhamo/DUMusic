/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.domain.fork.MixFiles
import com.maxrave.domain.fork.QueueTransition
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionPicture
import com.maxrave.simpmusic.server.bridge.PlayQueueDto
import com.maxrave.simpmusic.server.bridge.QueueKind
import com.maxrave.simpmusic.server.bridge.fork.Mix
import com.maxrave.simpmusic.server.bridge.fork.PreviewStep
import com.maxrave.simpmusic.server.http.HttpFailure
import com.maxrave.simpmusic.server.http.decodeBody
import com.maxrave.simpmusic.server.http.postCommand
import com.maxrave.simpmusic.server.http.respondJson
import com.maxrave.simpmusic.server.http.serverJson
import com.maxrave.simpmusic.server.route.ndjson
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.http.HttpRequestLifecycle
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondTextWriter
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable

@Serializable
internal data class MixQueueDto(val isOffered: Boolean, val canRestore: Boolean)

/** [sorted]: false when too few of the coming songs are analysed. */
@Serializable
internal data class MixSortedDto(val sorted: Boolean)

/** [transition] is null when nothing comes next. */
@Serializable
internal data class MixTransitionDto(val transition: TransitionDto?)

@Serializable
internal data class TransitionDto(
    val from: String,
    val to: String,
    val fromTitle: String,
    val toTitle: String,
    val isFirst: Boolean,
    val isLast: Boolean,
    val picture: TransitionPictureDto?,
)

@Serializable
internal data class TransitionPictureDto(
    val kind: String,
    val bars: Int,
    val fromBpm: Double,
    val toBpm: Double,
    val seconds: Double,
    val fromSec: Double,
    val toSec: Double,
    val start: Double,
    val end: Double,
    val from: TransitionDeckDto,
    val to: TransitionDeckDto,
    val barLines: List<Double>,
    val notes: List<String>,
    val preset: String,
    val length: Int,
    val beatMatch: String,
    val isEdited: Boolean,
    val isLocked: Boolean,
    val shapes: List<TransitionShapeDto>,
    val presets: List<String>,
    val lengths: List<Int>,
    val beatMatches: List<String>,
)

@Serializable
internal data class TransitionDeckDto(val sound: List<Float>, val volume: List<Float>, val bass: List<Float>)

@Serializable
internal data class TransitionShapeDto(val lane: String, val now: String, val names: List<String>)

@Serializable
internal enum class TransitionPart { PRESET, BARS, BEAT_MATCH, SHAPE, LOCK, RESET }

/** [lane] is the curve a SHAPE is for. */
@Serializable
internal data class ChangeTransitionDto(val from: String, val to: String, val part: TransitionPart, val value: String, val lane: String?)

@Serializable
internal data class MoveTransitionDto(
    val from: String,
    val to: String,
    val ahead: Int,
    val outgoing: Boolean,
    val bySec: Double,
    val exact: Boolean,
)

@Serializable
internal data class TransitionMovedDto(val moved: Boolean)

/** [at] is null while the preview is being prepared. */
@Serializable
internal data class TransitionPreviewDto(val at: Double?, val failed: Boolean)

@Serializable
internal data class MixFileDto(val path: String)

@Serializable
internal data class MixImportDto(val imported: ImportedMixesDto?)

@Serializable
internal data class ImportedMixesDto(
    val state: MixFiles.State,
    val name: String?,
    val refused: String?,
    val new: Int,
    val same: Int,
    val changes: List<String>,
    val notes: List<String>,
    val hasSongs: Boolean,
)

@Serializable
internal data class SaveMixesDto(val replace: Boolean)

/** [name] is for a file without one. */
@Serializable
internal data class PlayMixesDto(val name: String)

/** [exported]: false when there are no mixes, null when the file can't be written. */
@Serializable
internal data class MixExportDto(val exported: Boolean?)

internal fun Route.mixRoutes(
    mix: Mix,
    play: (PlayQueueDto) -> Unit,
) {
    get("/fork/mix/queue") { call.respondJson(MixQueueDto(mix.isOffered(), mix.canRestore())) }
    post("/fork/mix/best") { call.respondJson(MixSortedDto(mix.sort())) }
    postCommand("/fork/mix/best/restore") { mix.restore() }

    get("/fork/mix/transition") {
        val ahead = call.request.queryParameters["ahead"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        call.respondJson(MixTransitionDto(mix.look(ahead)?.toDto()))
    }
    postCommand("/fork/mix/transition/change") { body ->
        val asked = body.decodeBody<ChangeTransitionDto>()
        mix.change(SongPair(asked.from, asked.to), asked.toChange())
    }
    post("/fork/mix/transition/move") {
        val asked = call.receiveText().decodeBody<MoveTransitionDto>()
        val moved = mix.move(SongPair(asked.from, asked.to), asked.ahead.coerceAtLeast(0), asked.outgoing, asked.bySec, asked.exact)
        call.respondJson(TransitionMovedDto(moved))
    }
    // Closing the request ends the preview.
    route("/fork/mix/transition/preview") {
        install(HttpRequestLifecycle) { cancelCallOnClose = true }
        get {
            val from = call.request.queryParameters["from"] ?: throw noSong()
            val to = call.request.queryParameters["to"] ?: throw noSong()
            call.respondTextWriter(ndjson) {
                mix.preview(SongPair(from, to)).collect { step ->
                    write(serverJson.encodeToString(TransitionPreviewDto((step as? PreviewStep.Playing)?.at, step == PreviewStep.Failed)) + "\n")
                    flush()
                }
            }
        }
    }

    post("/fork/mix/files/import") {
        val file = call.receiveText().decodeBody<MixFileDto>()
        call.respondJson(MixImportDto(mix.import(file.path)?.toDto()))
    }
    post("/fork/mix/files/save") {
        val asked = call.receiveText().decodeBody<SaveMixesDto>()
        call.respondJson(MixImportDto(mix.save(asked.replace)?.toDto()))
    }
    postCommand("/fork/mix/files/play") { body ->
        val asked = body.decodeBody<PlayMixesDto>()
        val (tracks, name) = mix.imported() ?: throw HttpFailure(HttpStatusCode.NotFound, "No file was read")
        if (tracks.isNotEmpty()) play(PlayQueueDto(tracks, 0, null, name ?: asked.name, QueueKind.PLAYLIST, null))
    }
    post("/fork/mix/files/export") {
        val file = call.receiveText().decodeBody<MixFileDto>()
        call.respondJson(MixExportDto(mix.export(file.path)))
    }
}

private fun noSong() = HttpFailure(HttpStatusCode.BadRequest, "Two songs are required")

internal fun ChangeTransitionDto.toChange(): TransitionChange {
    fun oneOf(names: List<String>) = value.takeIf { it in names } ?: throw noSuchChange()
    return when (part) {
        TransitionPart.PRESET -> TransitionChange.Preset(oneOf(TransitionPicture.PRESETS))
        TransitionPart.BARS -> TransitionChange.Bars(oneOf(TransitionPicture.LENGTHS.map { it.toString() }).toInt())
        TransitionPart.BEAT_MATCH -> TransitionChange.BeatMatch(oneOf(TransitionPicture.BEAT_MATCHES))
        TransitionPart.SHAPE -> TransitionChange.Shape(lane ?: throw noSuchChange(), value)
        TransitionPart.LOCK -> TransitionChange.Lock(value.toBooleanStrictOrNull() ?: throw noSuchChange())
        TransitionPart.RESET -> TransitionChange.Reset
    }
}

private fun noSuchChange() = HttpFailure(HttpStatusCode.BadRequest, "Unknown change")

private fun QueueTransition.toDto() =
    TransitionDto(
        from = from.videoId,
        to = to.videoId,
        fromTitle = from.title,
        toTitle = to.title,
        isFirst = first,
        isLast = last,
        picture = picture?.toDto(),
    )

private fun TransitionPicture.toDto() =
    TransitionPictureDto(
        kind = kind,
        bars = bars,
        fromBpm = fromBpm,
        toBpm = toBpm,
        seconds = seconds,
        fromSec = fromSec,
        toSec = toSec,
        start = start,
        end = end,
        from = from.toDto(),
        to = to.toDto(),
        barLines = barLines,
        notes = notes,
        preset = preset,
        length = length,
        beatMatch = beatMatch,
        isEdited = edited,
        isLocked = locked,
        shapes = shapes.map { TransitionShapeDto(it.lane, it.now, it.names) },
        presets = TransitionPicture.PRESETS,
        lengths = TransitionPicture.LENGTHS,
        beatMatches = TransitionPicture.BEAT_MATCHES,
    )

private fun TransitionPicture.Deck.toDto() = TransitionDeckDto(sound.asList(), volume.asList(), bass.asList())

private fun MixFiles.Imported.toDto() =
    ImportedMixesDto(state, file.name, file.refused, file.new, file.same, file.changes, file.notes, file.songs.isNotEmpty())
