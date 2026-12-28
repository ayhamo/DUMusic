/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.lyrics

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.long
import org.junit.Assume
import org.simpmusic.fork.sources.model.LyricsLine
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The lyrics cases shared with our other players (`lyrics-cases.json`), run against the reader of the user's own
 * files. Groups for things other code does are listed in [NOT_HERE]; a group nobody knows fails.
 */
class LyricsCasesTest {
    private val failures = ArrayList<String>()
    private var passed = 0

    @Test
    fun sharedCases() {
        val folder = System.getenv("RULEBOOK_SPEC")
        Assume.assumeTrue("no rulebook (-PrulebookSpec=<folder>)", folder != null)
        val text = File(folder, "lyrics/lyrics-cases.json").readText()
        for ((group, cases) in Json.parseToJsonElement(text) as JsonObject) {
            if (group == "notes" || group in NOT_HERE) continue
            for (case in (cases as JsonArray).map { it as JsonObject }) run(group, case)
        }
        println("lyrics cases: $passed passed, ${failures.size} failed")
        assertTrue(passed > 0, "no cases were run")
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    private fun run(group: String, case: JsonObject) {
        val input = case["input"] as JsonObject
        when (group) {
            "parse", "lrcOffset" -> {
                val got = parseLyrics(input.str("text").orEmpty())?.lines.orEmpty()
                val want = (case["expect"] as JsonArray).map { it as JsonObject }
                check(group, case, got, got.size == want.size && got.zip(want).all { (line, expected) -> line.isAs(expected) })
            }
            "sungOnly" -> {
                val lines = (input["lines"] as JsonArray).map { it as JsonObject }
                val file = lines.map { "[${stamp(it.long("start"))}]${it.str("text")}" } + "[${stamp(lines.last().long("end"))}]"
                val got = parseLyrics(file.joinToString("\n"))?.lines?.map { line -> lines.indexOfFirst { it.long("start") == line.startMs } }
                val want = case["expect"].takeIf { it !is JsonNull }?.let { list -> (list as JsonArray).map { (it as JsonPrimitive).long.toInt() } }
                check(group, case, got, got == want)
            }
            else -> check(group, case, "an unknown group", false)
        }
    }

    /** Words are named only by the cases about them: the text, its start, and "bg" for a background voice. */
    private fun LyricsLine.isAs(expected: JsonObject): Boolean {
        val wanted = expected["words"] as? JsonArray ?: return startMs == expected.long("start")
        val had = words.map { Triple(it.text.trim(), it.startMs, it.background) }
        return startMs == expected.long("start") &&
            had == wanted.map { it as JsonArray }.map { word -> Triple((word[0] as JsonPrimitive).content, (word[1] as JsonPrimitive).long, word.size > 2) }
    }

    private fun check(group: String, case: JsonObject, got: Any?, ok: Boolean) {
        if (ok) passed++ else failures += "$group '${case.str("name")}': got $got, expected ${case["expect"]}"
    }

    private fun stamp(ms: Long) = "%02d:%02d.%03d".format(ms / 60_000, ms / 1_000 % 60, ms % 1_000)

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.long(key: String): Long = (this[key] as JsonPrimitive).long

    private companion object {
        /** `sides` runs in SidesCasesTest. The rest is the lyrics view's own timing, offset and gaps, which are SimpMusic's. */
        val NOT_HERE = setOf("sides", "currentLine", "offset", "gaps", "activeLines")
    }
}
