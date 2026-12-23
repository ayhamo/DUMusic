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
package org.simpmusic.fork.addons

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.simpmusic.fork.addons.check.SizeCheck
import org.simpmusic.fork.addons.match.SearchQueries
import org.simpmusic.fork.addons.match.TrackMatcher
import org.simpmusic.fork.addons.pick.Quality
import org.simpmusic.fork.addons.pick.RowPicker
import org.simpmusic.fork.addons.protocol.AddonAddress
import org.simpmusic.fork.addons.protocol.LenientJson
import org.simpmusic.fork.addons.protocol.Manifest
import org.simpmusic.fork.addons.protocol.RequestParams
import org.simpmusic.fork.addons.protocol.SearchRow
import org.simpmusic.fork.addons.protocol.StreamAnswer
import org.simpmusic.fork.addons.protocol.flag
import org.simpmusic.fork.addons.protocol.number
import org.simpmusic.fork.addons.protocol.objects
import org.simpmusic.fork.addons.protocol.text
import kotlin.test.Test
import kotlin.test.assertTrue

/** Every rulebook case about addons, read from copies of YT Music Extension's spec/addons JSON files. */
class RulebookTest {
    private val matcher = read("matcher-cases.json")
    private val picks = read("pick-cases.json")

    private fun read(name: String) =
        LenientJson.parseToJsonElement(javaClass.getResource("/rulebook/$name")!!.readText()) as JsonObject

    /** Runs all cases of a list, then says which failed. */
    private fun <T> run(name: String, cases: List<T>, case: (T) -> Pair<Any?, Any?>) {
        val failed = cases.mapNotNull { c ->
            val (want, got) = runCatching { case(c) }.getOrElse { "an answer" to it }
            if (want == got) null else "$c\n   want $want\n   got  $got"
        }
        println("RULEBOOK $name ${cases.size - failed.size}/${cases.size}")
        assertTrue(cases.isNotEmpty() && failed.isEmpty(), "$name: ${failed.size} of ${cases.size} failed\n${failed.joinToString("\n")}")
    }

    private fun song(o: JsonObject) = Song(
        id = "x",
        title = o["title"].text(),
        artist = o["artist"].text(),
        durationSec = o["durationSec"].number(),
        album = o["album"].text().ifEmpty { null },
        explicit = o["isExplicit"].flag(),
        isVideo = o["isVideo"].flag() ?: false,
        isrc = o["isrc"].text().ifEmpty { null },
    )

    private fun format(o: JsonObject) = AudioFormat(
        codec = o["codec"].text().ifEmpty { null },
        tier = o["tier"].text().ifEmpty { null }?.let(Tier::valueOf),
        bitDepth = o["bitDepth"].number()?.toInt(),
        sampleRate = o["sampleRate"].number()?.toInt(),
        kbps = o["bitrate"].number()?.toInt(),
    )

    private fun strings(e: JsonElement?) = (e as JsonArray).map { it.text() }

    @Test
    fun matcherCases() = run("matcher", matcher["cases"].objects()) { c ->
        val song = song(c["target"] as JsonObject)
        val rows = c["candidates"].objects().map { r ->
            SearchRow(
                id = r["id"].text(),
                title = r["title"].text(),
                artist = r["artist"].text(),
                album = r["album"].text().ifEmpty { null },
                durationSec = r["durationSec"].number(),
                explicit = (r["isExplicit"] ?: r["explicit"]).flag(),
            )
        }
        val expect = c["expect"] as JsonObject
        val scores = (expect["scores"] as JsonObject).mapValues { it.value.number()!!.toInt() }
        val ranked = TrackMatcher.ranked(rows, song)
        // Every accepted row, also one dropped for a better credited one.
        val scored = rows.mapNotNull { row -> TrackMatcher.score(row, song)?.let { row.id to it } }.toMap()
        (strings(expect["ranked"]) to scores) to (ranked.map { it.id } to scored)
    }

    @Test
    fun queries() = run("queries", matcher["queries"].objects()) { strings(it["expect"]) to SearchQueries.of(song(it["target"] as JsonObject)) }

    @Test
    fun rowsToOpen() = run("rowsToOpen", picks["rowsToOpen"].objects()) { c ->
        val opt = c["opt"] as? JsonObject
        val slack = RowPicker.slack(opt?.get("slackSec").number() ?: 5.0, opt?.get("forDownload").flag() ?: false)
        val got = RowPicker.pick(c["rows"].objects().map { SearchRow.read(it) }, song(c["target"] as JsonObject), slack)
        val expect = c["expect"] as JsonObject
        (strings(expect["open"]) to expect["refused"].objects().map { it["id"].text() to it["why"].text() }) to
            (got.open.map { it.id } to got.refused.map { it.id to it.why })
    }

    @Test
    fun tierOf() = run("tierOf", (picks["tierOf"] as JsonArray).map { it as JsonArray }) { (text, tier) ->
        tier.text().ifEmpty { null } to Tier.of(text.text())?.name
    }

    @Test
    fun kbps() = run("kbps", (picks["kbps"] as JsonArray).map { it as JsonArray }) { (row, kbps) ->
        kbps.number()?.toInt() to SearchRow.read(row as JsonObject).kbps
    }

    @Test
    fun probeVerdict() = run("probeVerdict", picks["probeVerdict"].objects()) { c ->
        val head = c["head"] as JsonObject
        val row = c["row"] as JsonObject
        val total = SizeCheck.totalBytes(
            head["status"].number()?.toInt(),
            head["contentRange"].text().ifEmpty { null },
            head["contentLength"].text().ifEmpty { null },
        )
        val got = SizeCheck.refusal(total, format(row).tier, row["kbps"].number()?.toInt(), c["songSec"].number(), c["slackSec"].number()!!)
        (c["expect"] as JsonObject)["why"].text().ifEmpty { null } to got
    }

    @Test
    fun paramsFor() = run("paramsFor", picks["paramsFor"].objects()) { c ->
        val got = RequestParams.of(Manifest.read(c["manifest"] as JsonObject), Tier.valueOf(c["tier"].text()), c["picked"].text().ifEmpty { null })
        (c["expect"] as JsonArray).map { pair -> strings(pair).let { it[0] to it[1] } } to got
    }

    @Test
    fun readStream() = run("readStream", picks["readStream"].objects()) { c ->
        val expect = c["expect"] as JsonObject
        val got: Map<String, Any?> = when (val answer = StreamAnswer.read(c["answer"] as JsonObject)) {
            is StreamAnswer.Miss -> mapOf("miss" to answer.why)
            is StreamAnswer.Offer -> mapOf(
                "codec" to answer.format.codec,
                "transport" to answer.transport.name.lowercase(),
                "tier" to answer.format.tier?.name,
                "sampleRate" to answer.format.sampleRate,
                "bitDepth" to answer.format.bitDepth,
                "bitrate" to answer.format.kbps,
                "headers" to answer.headers,
                "cached" to answer.cached,
            )
        }
        val want: Map<String, Any?> = expect.mapValues { (key, v) ->
            when {
                v is JsonObject -> v.mapValues { it.value.text() }
                v is JsonNull -> null
                key == "cached" -> v.jsonPrimitive.booleanOrNull
                else -> v.number()?.toInt() ?: v.text()
            }
        }
        want to got.filterKeys { it in want }
    }

    @Test
    fun baseOf() = run("baseOf", (picks["baseOf"] as JsonArray).map { it as JsonArray }) { (pasted, base) ->
        base.text() to AddonAddress.baseOf(pasted.text())
    }

    @Test
    fun sameAddon() = run("sameAddon", (picks["sameAddon"] as JsonArray).map { it as JsonArray }) { (a, b, same) ->
        same.flag() to AddonAddress.same(a.text(), b.text())
    }

    @Test
    fun qualityRank() = run("qualityRank", picks["qualityRank"].objects()) { c ->
        c["expect"].number()?.toInt() to Quality.rank(format(c["stream"] as JsonObject))
    }

    @Test
    fun floorVerdict() = run("floorVerdict", picks["floorVerdict"].objects()) { c ->
        c["expect"].text().takeIf { it != "true" } to Quality.floorRefusal(format(c["stream"] as JsonObject), c["ytKbps"].number()?.toInt())
    }

    @Test
    fun upgradeWanted() = run("upgradeWanted", picks["upgradeWanted"].objects()) { c ->
        val want = (c["expect"] as? JsonObject)?.let { Quality.Upgrade(it["aboveOnly"].flag()!!, it["minRank"].number()!!.toInt()) }
        want to Quality.upgradeWanted(format(c["stream"] as JsonObject), Tier.valueOf(c["tier"].text()), c["cached"].flag()!!)
    }
}
