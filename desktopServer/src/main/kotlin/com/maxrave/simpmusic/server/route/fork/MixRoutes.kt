/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.domain.fork.AnalysisProgress
import com.maxrave.domain.fork.BestMixResult
import com.maxrave.domain.fork.DrawingChange
import com.maxrave.domain.fork.DrawingRefusal
import com.maxrave.domain.fork.MixFiles
import com.maxrave.domain.fork.MixOutlook
import com.maxrave.domain.fork.MixOverview
import com.maxrave.domain.fork.MixesUnsaved
import com.maxrave.domain.fork.MoveHeld
import com.maxrave.domain.fork.MoveStep
import com.maxrave.domain.fork.QueueAnalysis
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionOverview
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
internal data class MixQueueDto(val isOffered: Boolean, val canRestore: Boolean, val outlook: MixOutlook)

@Serializable
internal data class MixSortedDto(val state: BestMixResult.State, val sorted: Int, val checked: Int, val onTheBeat: Int, val saved: Int)

/** [done]: false when it can't be now: a mix is playing, or none is ahead. */
@Serializable
internal data class MixDoneDto(val done: Boolean)

@Serializable
internal data class MixShownDto(val on: Boolean)

@Serializable
internal data class HearTransitionDto(val from: String, val to: String)

/** [transition] is null while nothing plays. */
@Serializable
internal data class MixTransitionDto(val transition: TransitionDto?)

/** [to] is null when nothing comes next. [steps]: how many pairs lie before this one. [isEdited] and [canUndo] also hold without a [picture], and [fault] says why there is none. [unsaved]: why changes aren't kept. [heardSec]: how far the mix that is heard is, from its start. */
@Serializable
internal data class TransitionDto(
    val from: MixSongDto,
    val to: MixSongDto?,
    val isHeard: Boolean,
    val heardSec: Double?,
    val steps: Int,
    val isLast: Boolean,
    val isEdited: Boolean,
    val canUndo: Boolean,
    val picture: TransitionPictureDto?,
    val fault: String?,
    val progress: AnalysisProgressDto?,
    val queue: QueueAnalysisDto?,
    val unsaved: MixesUnsaved?,
)

/** [bpm], [camelot] and [key] are null while they aren't known. */
@Serializable
internal data class MixSongDto(
    val id: String,
    val title: String,
    val artists: String,
    val artwork: String?,
    val bpm: Double?,
    val camelot: String?,
    val key: String?,
    val seconds: Double?,
)

@Serializable
internal data class AnalysisProgressDto(val stage: AnalysisProgress.Stage, val percent: Int, val reason: String?, val ofNext: Boolean)

@Serializable
internal data class QueueAnalysisDto(
    val state: QueueAnalysis.State,
    val before: Int,
    val now: Int,
    val failed: Int,
    val tooLong: Int,
    val all: Int,
    val most: Int,
    val waiting: Boolean,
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
    val beats: List<Double>,
    val isPlaced: Boolean,
    val unit: String,
    val lines: List<DrawnLineDto>,
    val reason: String?,
    val warnings: List<String>,
    val noLoop: String?,
    val isPassed: Boolean,
    val isAnalysed: Boolean,
    val hasBuildUp: Boolean,
    val heardFrom: Double,
    val preset: String,
    val length: Int,
    val beatMatch: String,
    val isLocked: Boolean,
    val shapes: List<TransitionShapeDto>,
    val presets: List<String>,
    val lengths: List<Int>,
    val beatMatches: List<String>,
)

@Serializable
internal data class TransitionDeckDto(
    val low: List<Float>,
    val mid: List<Float>,
    val high: List<Float>,
    val curves: List<TransitionCurveDto>,
    val rate: Double,
    val bar: Int?,
    val firstBar: Double,
    val barSec: Double,
    val least: Double,
    val most: Double,
    val lateSec: Double,
)

@Serializable
internal data class TransitionCurveDto(val name: String, val heights: List<Float>)

@Serializable
internal data class DrawnLineDto(val curve: String, val lane: String, val outgoing: Boolean, val points: List<DrawnPointDto>, val byHand: Boolean)

@Serializable
internal data class DrawnPointDto(val sec: Double, val height: Double)

@Serializable
internal data class TransitionShapeDto(val lane: String, val now: String, val names: List<String>)

@Serializable
internal enum class TransitionPart { PRESET, BARS, BEAT_MATCH, SHAPE, LATE, UNPLACE, LOCK, RESET }

/** [lane] is the curve a SHAPE is for. */
@Serializable
internal data class ChangeTransitionDto(val from: String, val to: String, val part: TransitionPart, val value: String, val lane: String?)

@Serializable
internal data class MoveTransitionDto(
    val from: String,
    val to: String,
    val outgoing: Boolean,
    val bySec: Double,
    val step: MoveStep,
)

/** [held]: why the song didn't get as far as asked. */
@Serializable
internal data class TransitionMovedDto(val held: MoveHeld?)

@Serializable
internal enum class DrawingStep { START, LINE, DELETE, REPEAT, UNDO }

/** [curve] is the lane for START. What a step doesn't need is null. */
@Serializable
internal data class DrawTransitionDto(
    val from: String,
    val to: String,
    val step: DrawingStep,
    val curve: String?,
    val outgoing: Boolean,
    val index: Int?,
    val points: List<DrawnPointDto>?,
    val start: Double?,
    val length: Double?,
)

@Serializable
internal data class DrawnDto(val refused: DrawingRefusal?)

@Serializable
internal data class AnalyseQueueDto(val on: Boolean)

/** [at] is null while the preview is being prepared. */
@Serializable
internal data class TransitionPreviewDto(val at: Double?, val failed: Boolean)

@Serializable
internal data class MixFileDto(val path: String)

/** Only the mix of [from] and [to], or all without them. */
@Serializable
internal data class ExportMixesDto(val path: String, val from: String?, val to: String?)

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
    get("/fork/mix/queue") { call.respondJson(MixQueueDto(mix.isOffered(), mix.canRestore(), mix.outlook())) }
    post("/fork/mix/best") { call.respondJson(mix.sort().let { MixSortedDto(it.state, it.sorted, it.checked, it.onTheBeat, it.saved) }) }
    post("/fork/mix/best/restore") { call.respondJson(MixDoneDto(mix.restore())) }
    postCommand("/fork/mix/shown") { body -> mix.shown(body.decodeBody<MixShownDto>().on) }

    get("/fork/mix/transition") {
        val asked = call.request.queryParameters
        val of = asked["from"]?.let { from -> asked["to"]?.let { SongPair(from, it) } }
        call.respondJson(MixTransitionDto(mix.look(of, asked["steps"]?.toIntOrNull() ?: 0, asked["by"]?.toIntOrNull() ?: 0)?.let { (overview, heardSec) -> overview.toDto(heardSec) }))
    }
    postCommand("/fork/mix/transition/change") { body ->
        val asked = body.decodeBody<ChangeTransitionDto>()
        mix.change(SongPair(asked.from, asked.to), asked.toChange())
    }
    post("/fork/mix/transition/draw") {
        val asked = call.receiveText().decodeBody<DrawTransitionDto>()
        call.respondJson(DrawnDto(mix.draw(SongPair(asked.from, asked.to), asked.toChange())))
    }
    postCommand("/fork/mix/queue/analyse") { body -> mix.analyseQueue(body.decodeBody<AnalyseQueueDto>().on) }
    post("/fork/mix/transition/move") {
        val asked = call.receiveText().decodeBody<MoveTransitionDto>()
        call.respondJson(TransitionMovedDto(mix.move(SongPair(asked.from, asked.to), asked.outgoing, asked.bySec, asked.step)))
    }
    post("/fork/mix/transition/hear") {
        val asked = call.receiveText().decodeBody<HearTransitionDto>()
        call.respondJson(MixDoneDto(mix.hear(SongPair(asked.from, asked.to))))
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
        val asked = call.receiveText().decodeBody<ExportMixesDto>()
        val pair = asked.from?.let { from -> asked.to?.let { SongPair(from, it) } }
        call.respondJson(MixExportDto(mix.export(asked.path, pair)))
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
        TransitionPart.LATE -> TransitionChange.Late(value.toDoubleOrNull()?.takeIf { it.isFinite() } ?: throw noSuchChange())
        TransitionPart.UNPLACE -> TransitionChange.Unplace
        TransitionPart.LOCK -> TransitionChange.Lock(value.toBooleanStrictOrNull() ?: throw noSuchChange())
        TransitionPart.RESET -> TransitionChange.Reset
    }
}

private fun noSuchChange() = HttpFailure(HttpStatusCode.BadRequest, "Unknown change")

internal fun DrawTransitionDto.toChange(): DrawingChange {
    fun <T> T?.needed(): T = this ?: throw noSuchChange()
    return when (step) {
        DrawingStep.START -> DrawingChange.Start(curve.needed())
        DrawingStep.LINE -> DrawingChange.Line(curve.needed(), outgoing, points.needed().map { it.sec to it.height })
        DrawingStep.DELETE -> DrawingChange.Delete(curve.needed(), outgoing, index.needed())
        DrawingStep.REPEAT -> DrawingChange.Repeat(curve.needed(), start.needed(), length.needed())
        DrawingStep.UNDO -> DrawingChange.Undo
    }
}

private fun MixOverview.toDto(heardSec: Double?) =
    TransitionDto(
        from = from.toDto(),
        to = to?.toDto(),
        isHeard = heard,
        heardSec = heardSec,
        steps = steps,
        isLast = last,
        isEdited = edited,
        canUndo = canUndo,
        picture = picture?.let { it.toDto(it.overview) },
        fault = fault,
        progress = progress?.let { AnalysisProgressDto(it.stage, it.stage.percent, it.reason, ofNext) },
        queue = queue?.let { QueueAnalysisDto(it.state, it.before, it.now, it.failed, it.tooLong, it.all, it.most, it.waiting) },
        unsaved = unsaved,
    )

private fun MixOverview.Song.toDto() =
    MixSongDto(
        id = track.videoId,
        title = track.title,
        artists = track.artists.orEmpty().joinToString { it.name },
        artwork = track.thumbnails?.lastOrNull()?.url,
        bpm = facts?.bpm?.takeIf { it > 0 },
        camelot = facts?.camelot,
        key = facts?.key,
        seconds = facts?.seconds ?: track.durationSeconds?.toDouble(),
    )

private fun TransitionPicture.toDto(more: TransitionOverview) =
    TransitionPictureDto(
        kind = kind,
        bars = bars,
        fromBpm = fromBpm,
        toBpm = toBpm,
        seconds = seconds,
        fromSec = fromSec,
        toSec = toSec,
        start = more.start,
        end = more.end,
        from = more.from.toDto(),
        to = more.to.toDto(),
        beats = more.beats,
        isPlaced = more.placed,
        unit = more.unit,
        lines = more.lines.map { line -> DrawnLineDto(line.curve, line.lane, line.outgoing, line.points.map { DrawnPointDto(it.first, it.second) }, line.byHand) },
        reason = more.reason,
        warnings = more.warnings,
        noLoop = more.noLoop,
        isPassed = more.passed,
        isAnalysed = more.analysed,
        hasBuildUp = more.buildUp,
        heardFrom = more.heardFrom,
        preset = preset,
        length = length,
        beatMatch = beatMatch,
        isLocked = locked,
        shapes = shapes.map { TransitionShapeDto(it.lane, it.now, it.names) },
        presets = TransitionPicture.PRESETS,
        lengths = TransitionPicture.LENGTHS,
        beatMatches = TransitionPicture.BEAT_MATCHES,
    )

private fun TransitionOverview.Side.toDto() =
    TransitionDeckDto(
        low = low.asList(),
        mid = mid.asList(),
        high = high.asList(),
        curves = curves.map { TransitionCurveDto(it.name, it.heights.asList()) },
        rate = rate,
        bar = bar,
        firstBar = firstBar,
        barSec = barSec,
        least = least,
        most = most,
        lateSec = lateSec,
    )

private fun MixFiles.Imported.toDto() =
    ImportedMixesDto(state, file.name, file.refused, file.new, file.same, file.changes, file.notes, file.songs.isNotEmpty())
