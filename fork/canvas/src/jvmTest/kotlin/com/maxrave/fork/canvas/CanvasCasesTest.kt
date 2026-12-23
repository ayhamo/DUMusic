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
package com.maxrave.fork.canvas

import com.maxrave.domain.fork.CanvasMatch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The canvas cases shared with our other players (`canvas-cases.json`), run against this app's code. Groups for
 * things this app does its own way are listed in [NOT_OURS]; a group nobody knows fails.
 */
class CanvasCasesTest {
    private val failures = ArrayList<String>()
    private var passed = 0

    @Test
    fun sharedCases() {
        val text = javaClass.getResource("/canvas-cases.json")!!.readText()
        val skipped = ArrayList<String>()
        for ((group, cases) in Json.parseToJsonElement(text) as JsonObject) {
            if (group == "notes") continue
            for (case in (cases as JsonArray).map { it as JsonObject }) {
                val kind = case.str("kind")?.let { "$group/$it" } ?: group
                if (group in NOT_OURS || kind in NOT_OURS) skipped += kind else run(group, case)
            }
        }
        println("canvas cases: $passed passed, ${failures.size} failed, ${skipped.size} not ours (${skipped.groupingBy { it }.eachCount()})")
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    private fun check(
        group: String,
        case: JsonObject,
        got: Any?,
        ok: Boolean,
    ) {
        if (ok) passed++ else failures += "$group '${case.str("name")}': got $got, expected ${case["expect"]}"
    }

    private fun run(
        group: String,
        case: JsonObject,
    ) {
        val want = case["expect"]
        val input = case["input"] as? JsonObject ?: case

        fun same(got: Any?) = check(group, case, got, plain(want) == plain(got))

        when (group) {
            "sourceOrder" -> {
                val enabled = if ("enabled" in input) sources(input["enabled"]) else CanvasSource.entries
                val order =
                    (sources(input["order"]) + RULEBOOK_ORDER).distinct().filter {
                        it in enabled && (if (it == CanvasSource.APPLE) input.bool("coversEnabled") else input.bool("canvasEnabled")) &&
                            (it != CanvasSource.SPOTIFY || input.bool("spotifyAvailable"))
                    }
                val found = mapOf(CanvasSource.MUSIC_VIDEO to input.str("video"), CanvasSource.SPOTIFY to input.str("spotify"), CanvasSource.APPLE to input.str("apple"))
                same(selectCanvas(found, order, strings(input["failed"]).toSet(), sources(input["pending"]).toSet()))
            }
            "cache" -> {
                // Only misses are kept as text here; found loops are files.
                val at = input.str("value").orEmpty().substringBefore('|')
                val misses = Misses().apply { load("song\t$at") }
                if (input.str("value").orEmpty().substringAfter('|', "").isEmpty()) {
                    same("miss".takeIf { '|' in input.str("value").orEmpty() && misses.has("song", input.long("now")) })
                }
            }
            "spotifyMatch" ->
                same(
                    CanvasMatch.spotify(
                        CanvasMatch.Song(input.str("title").orEmpty(), input.str("artist").orEmpty(), input.str("primary"), input.str("album"), input.longOrNull("durationMs")),
                        CanvasMatch.Song(input.str("foundTitle").orEmpty(), input.str("foundArtist").orEmpty(), input.str("foundPrimary"), input.str("foundAlbum"), input.longOrNull("foundDurationMs")),
                    ),
                )
            "spotifyMedia" -> same(CanvasMatch.trustedSpotifyMedia(case.str("url")))
            "videoMatch" -> {
                val song = case.obj("song")
                val names = song.arr("artists").joinToString(" & ") { (it as JsonObject).str("name").orEmpty() }
                val videos =
                    case.arr("videos").map { it as JsonObject }.map {
                        VideoHit(it.str("id")!!, it.str("title").orEmpty(), (it.arr("artists")[0] as JsonObject).str("name").orEmpty(), it.long("durationSec"))
                    }
                same(VideoMatch.pick(song.str("title").orEmpty(), VideoMatch.artists(names), song.long("durationSec"), videos)?.id)
            }
            "videoArtists" -> same(VideoMatch.artists(input.str("artist")))
            "titleGate" -> same(VideoGate.titleSays(input.str("songTitle").orEmpty(), input.str("videoTitle").orEmpty()))
            "clipFind" -> clipFind(case, input)
            "bestPart" -> {
                val got = BestPart.peakMs(case.arr("intensity").map(::num).toDoubleArray(), case.long("segmentMs"), case.long("durationMs"))
                check(group, case, got, if (isNull(want)) got < 0 else abs(got - num(want)) <= 0.5)
            }
            "chorus" -> same(BestPart.chorusMs(input.arr("lines").map { it as JsonObject }.map { TimedLine(it.long("timeMs"), it.str("text").orEmpty()) }, input.long("durationMs")))
            "snap" -> {
                val tempo = (input["tempo"] as? JsonObject)?.let { BestPart.Tempo(it.num("bpm"), it.bool("steady"), it.long("firstBeatMs")) }
                same(BestPart.snap(input.long("targetMs"), input.arr("lineStarts").map { num(it).toLong() }, tempo))
            }
            "bestPartButton" -> same(BestPart.showButton(input.long("atMs"), input.long("startMs"), input.long("knownAtMs")))
            "noFrames" -> same(StoryboardJudge.noFrames(case.long("lengthMs")).toList())
            "bars" -> {
                val got = StoryboardJudge.bars(frames(case["frames"]))
                check(group, case, got.toList(), got.indices.all { near(got[it].toDouble(), num((want as JsonArray)[it]), 1e-6) })
            }
            "still" -> same(StoryboardJudge.still(frames(case["frames"]), floats(case["bars"])))
            "windows" -> {
                val got = StoryboardJudge.windows(frames(case["frames"]), case.long("intervalMs"), case.long("lengthMs"), barsOf(case))
                val expected = (want as JsonArray).map { it as JsonArray }
                val ok =
                    got.size == expected.size &&
                        got.zip(expected).all { (g, e) -> g.startMs == num(e[0]).toLong() && g.endMs == num(e[1]).toLong() && near(g.score, num(e[2]), 1e-9) }
                check(group, case, got, ok)
            }
            "choose" -> {
                val windows = case.arr("windows").map { it as JsonArray }.map { StoryboardJudge.Window(num(it[0]).toLong(), num(it[1]).toLong(), num(it[2])) }
                same(StoryboardJudge.choose(windows, case.long("lengthMs"), case.longOrNull("peakMs"), case.longOrNull("chorusMs"))?.startMs)
            }
            "cropX" -> {
                val got = StoryboardJudge.cropX(frames(case["frames"]), barsOf(case))
                check(group, case, got, near(got.toDouble(), num(want), 1e-6))
            }
            "loopEnd" -> {
                val (pictures, times) = timed(case["frames"])
                val got = LoopEnd.end(pictures, times, case.long("framesEndMs"))
                check(group, case, got, if ((want as JsonObject).bool("flashing")) got == -1L else got == want.long("endMs"))
            }
            "judge" -> {
                val got = StoryboardJudge.judge(frames(case["frames"]), case.long("intervalMs"), case.long("lengthMs"), case.longOrNull("peakMs"), case.longOrNull("chorusMs"))
                val ok = if (want is JsonObject) got?.startMs == want.long("startMs") && got.endMs == want.long("endMs") else got == null
                check(group, case, got?.startMs, ok)
            }
            "settings" -> same(CanvasSource.parseOrder(input.str("stored"), RULEBOOK_ORDER).map { it.id })
            "songMenu" -> {
                val got = videoRows(input.bool("canvasOn") && input.bool("useVideos"), input.bool("isSong"), input.bool("hasLoop"), input.bool("loopOff"), input.bool("loopShows"))
                val expected = want as JsonObject
                check(group, case, got, got == VideoRows(expected.bool("canvasSwitch"), expected.bool("pickVideo"), expected.bool("pickPart"), expected.bool("notThisVideo")))
            }
            "pickPart" -> {
                val got = pickPart(input.long("startMs"), input.arr("others").map { num(it).toLong() }, input.long("pickMs"))
                val expected = want as JsonObject
                check(group, case, got, got == expected.long("startMs") to expected.arr("others").map { num(it).toLong() })
            }
            "videoChoices" -> same(videoChoices(strings(input["found"]), strings(input["rejected"]).toSet(), input.str("pairing")) { it })
            "songReset" -> {
                val stored = input.obj("choice")
                val part = stored["part"] as? JsonObject
                val off = setOfNotNull(CanvasSource.MUSIC_VIDEO.takeIf { stored.bool("loopOff") }, CanvasSource.SPOTIFY.takeIf { stored.bool("spotifyOff") }, CanvasSource.APPLE.takeIf { stored.bool("coverOff") })
                val choice = SongChoice(off, stored.str("picked"), part?.long("startMs"), part?.str("video"), strings(stored["rejected"]).toSet(), CanvasSource.of(stored.str("use")))
                check(group, case, choice, choice.isDefault != (want as JsonPrimitive).booleanOrNull && SongChoice.parse(choice.line()) == choice)
            }
            else -> check(group, case, "an unknown group", false)
        }
    }

    /** The search's order on a made-up YouTube. */
    private fun clipFind(
        case: JsonObject,
        input: JsonObject,
    ) {
        val song = input.obj("song")
        val title = song.str("title").orEmpty()
        val videos = input.obj("videos")
        val choice = song["choice"] as? JsonObject
        val lyricFirst = input.bool("lyricFirst")

        fun video(id: String) = (videos[id] as? JsonObject).let { VideoHit(id, it?.str("title").orEmpty(), "", 0, it?.str("type")) }
        val got =
            findClip(
                songTitle = title,
                isSong = !song.bool("notASong"),
                picked = choice?.str("picked")?.takeIf { it !in strings(choice["rejected"]) }?.let(::video),
                onlyPicked = choice?.bool("only") == true,
                first = { input.str("first")?.takeIf { !lyricFirst }?.let(::video) },
                others = { strings(input["others"]).map(::video) },
                lyricVideo = { input.str("first")?.takeIf { lyricFirst }?.let(::video) },
            ) { hit, own ->
                val about = videos[hit.id] as JsonObject
                when {
                    !own && !VideoGate.official(about.str("type")) -> Gated.Refused(VideoGate.Refusal.NOT_OFFICIAL)
                    !own && VideoGate.titleSays(title, about.str("title").orEmpty()) -> Gated.Refused(VideoGate.Refusal.TITLE)
                    about.str("status") != "OK" -> Gated.Refused(VideoGate.Refusal.RESTRICTED)
                    about.bool("still") -> Gated.Refused(VideoGate.Refusal.STILL)
                    else -> Gated.Pass(hit.id)
                }
            }
        val want = case["expect"] as JsonObject
        val ok = got.videoId == want.str("videoId") && got.value == want.str("videoId") && got.why?.name == want.str("why") && got.otherSearches.toLong() == want.long("otherSearches")
        check("clipFind", case, got, ok)
    }

    private fun plain(value: Any?): Any? =
        when (value) {
            null, JsonNull -> null
            is JsonArray, is List<*> -> (value as List<*>).map(::plain)
            is JsonPrimitive -> value.booleanOrNull ?: value.doubleOrNull?.takeIf { !value.isString } ?: value.content
            is Number -> value.toDouble()
            else -> value
        }

    private fun sources(names: JsonElement?) =
        strings(names).map {
            when (it) {
                "YOUTUBE_MUSIC_VIDEO" -> CanvasSource.MUSIC_VIDEO
                "SPOTIFY" -> CanvasSource.SPOTIFY
                else -> CanvasSource.APPLE
            }
        }

    private fun strings(list: JsonElement?) = (list as? JsonArray).orEmpty().map { (it as JsonPrimitive).content }

    private fun barsOf(case: JsonObject) = if ("bars" in case) floats(case["bars"]) else FloatArray(4)

    private fun floats(list: JsonElement?) = (list as JsonArray).map { num(it).toFloat() }.toFloatArray()

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    private fun JsonObject.obj(key: String): JsonObject = this[key] as JsonObject
    private fun JsonObject.arr(key: String): JsonArray = this[key] as JsonArray
    private fun JsonObject.num(key: String): Double = num(this[key])
    private fun JsonObject.long(key: String): Long = Math.round(num(key))
    private fun JsonObject.longOrNull(key: String): Long? = this[key]?.takeIf { it !is JsonNull }?.let { Math.round(num(it)) }
    private fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
    private fun num(e: JsonElement?): Double = (e as? JsonPrimitive)?.doubleOrNull ?: 0.0
    private fun isNull(e: JsonElement?) = e == null || e is JsonNull
    private fun near(a: Double, b: Double, tol: Double) = abs(a - b) <= tol

    /** A 32 x 18 grid as the notes write it: flat, texture with bars, or columns. */
    private fun frame(o: JsonElement): IntArray {
        val f = o as JsonObject
        val g = IntArray(W * H)
        when {
            f.containsKey("flat") -> g.fill(f.long("flat").toInt())
            f.containsKey("cols") -> {
                val cols = f.arr("cols")
                for (y in 0 until H) for (x in 0 until W) g[y * W + x] = Math.round(num(cols[x])).toInt()
            }
            else -> {
                val seed = f.long("texture").toInt()
                val bar = f.long("barValue").toInt()
                val b = f.arr("bars").map { Math.round(num(it)).toInt() }
                for (y in 0 until H) for (x in 0 until W) {
                    val inBar = x < b[0] || x >= W - b[2] || y < b[1] || y >= H - b[3]
                    g[y * W + x] = if (inBar) bar else 60 + (x * 37 + y * 11 + seed * 53) % 120
                }
            }
        }
        return g
    }

    private fun frames(o: JsonElement?): List<IntArray> = (o as JsonArray).map(::frame)

    /** A timed list: the frames, and their times. */
    private fun timed(o: JsonElement?): Pair<List<IntArray>, LongArray> {
        val m = o as JsonObject
        val fps30 = m.bool("fps30")
        val every = if (fps30) 0 else m.long("everyMs")
        val out = ArrayList<IntArray>()
        val times = ArrayList<Long>()
        for (run in m.arr("runs")) {
            val r = run as JsonArray
            val f = frame(r[1])
            repeat(Math.round(num(r[0])).toInt()) {
                val i = out.size
                times += if (fps30) Math.floor(i * 1000.0 / 30).toLong() else i * every
                out += f
            }
        }
        return out to times.toLongArray()
    }

    private companion object {
        val RULEBOOK_ORDER = listOf(CanvasSource.MUSIC_VIDEO, CanvasSource.SPOTIFY, CanvasSource.APPLE)

        /** SimpMusic's own Apple search, player backdrop and settings, and the Spotify lookup without a sign-in. */
        val NOT_OURS =
            setOf(
                "appleScore", "appleRank", "appleToken", "appleMotion", "spotifyTotp", "spotifyCanvas", "display", "backdrop", "badge",
                "cache/key", "settings/settingsEnabled", "settings/appleVariant",
            )
    }
}
