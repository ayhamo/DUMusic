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
package fork.analysis.apple

import fork.analysis.number
import fork.analysis.rows
import fork.analysis.rulebook
import fork.automix.plan.ForkV2Analysis
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.Test

/** The rulebook's apple-cases.json, and one check on real samples. */
class AppleCasesTest {
    private fun beatsOf(case: Map<*, *>): List<Double> {
        val b = case["beats"] as Map<*, *>
        val out = List(b.number("count").toInt()) { b.number("startMs") + it * b.number("stepMs") }
        val then = b["then"] as? Map<*, *> ?: return out
        return out + List(then.number("count").toInt()) { out.last() + (it + 1) * then.number("stepMs") }
    }

    private fun song(case: Map<*, *>, beats: List<Double>): AppleSong {
        val bars = case["bars"] as? Map<*, *>
        val lines = if (bars == null) emptyList() else beats.indices.filter { it >= bars.number("fromBeat") && (it - bars.number("fromBeat").toInt()) % bars.number("every").toInt() == 0 }.map { beats[it] + bars.number("plusMs") }
        return AppleSong.of(
            "1", (case["appleDurationSec"] as? Number ?: case["durationSec"] as Number).toDouble(),
            mapOf("beats" to mapOf("beatsInMilliseconds" to beats, "barsInMilliseconds" to lines), "key" to mapOf("main" to case["key"])),
        )
    }

    @Test
    fun offsets() {
        for (case in rulebook("apple-cases.json").rows("offset")) {
            val beats = beatsOf(case)
            val length = case.number("durationSec")
            val values = DoubleArray((length * 100).toInt() + 100)
            for (p in case.rows("pulses")) for (ms in beats) {
                val t = ms / 1000
                if (t < p.number("from") || t >= p.number("to")) continue
                val i = halfUp((t + p.number("lagMs") / 1000) / 0.01)
                if (i in values.indices) values[i] = max(values[i], p.number("value"))
            }
            val got = AppleTimes.check(song(case, beats), OnsetEnvelope.Curve(0.0, 0.01, values), length)
            val want = case["expect"] as Map<*, *>
            if (want["ok"] == true) assertEquals(want.number("offsetSec"), assertNotNull(got.offsetSec, "${case["name"]}: ${got.why}"), 0.006, "${case["name"]}")
            else assertNull(got.offsetSec, "${case["name"]}: ${got.why}")
        }
    }

    @Test
    fun intoOurAnalysis() {
        for (case in rulebook("apple-cases.json").rows("map")) {
            val name = "${case["name"]}"
            val a = ForkV2Analysis().apply { durationSec = case.number("durationSec") }
            AppleTimes.write(song(case, beatsOf(case)), case.number("offsetSec"), emptyList(), a)
            val want = case["expect"] as Map<*, *>
            for ((field, value) in want) {
                val got: Any? =
                    when (field) {
                        "bpm" -> a.bpm.takeIf { !it.isNaN() }
                        "beatIntervalSec" -> a.beatIntervalSec.takeIf { !it.isNaN() }
                        "firstDownbeatSec" -> a.firstDownbeatSec.takeIf { !it.isNaN() }
                        "gridConfidence" -> a.gridConfidence.takeIf { a.headBeats != null }
                        "keyName" -> a.keyName
                        "camelot" -> if (value is Map<*, *>) mapOf("num" to a.camelotNum.toDouble(), "letter" to "${a.camelotLetter}") else if (a.camelotNum == 0) null else "${a.camelotNum}${a.camelotLetter}"
                        "keyConfidence" -> a.keyConfidence.takeIf { a.keyName != null }
                        "headBeats" -> if (value is Boolean) a.headBeats != null else a.headBeats
                        "tailBeats" -> if (value is Boolean) a.tailBeats != null else a.tailBeats
                        "tailGrid" -> if (value is Boolean) a.tailGrid != null else a.tailGrid
                        else -> { println("APPLE $name: '$field' = $value isn't checked"); continue }
                    }
                if (value is Number && got is Number) assertEquals(value.toDouble(), got.toDouble(), 0.002, "$name: $field")
                else if (value is Map<*, *> && got is Map<*, *>) assertEquals(value.mapValues { (it.value as? Number)?.toDouble() ?: it.value }, got, "$name: $field")
                else assertEquals(value, got, "$name: $field")
            }
        }
    }

    @Test
    fun voices() {
        for (case in rulebook("apple-cases.json").rows("vocals")) {
            val voices = case.rows("spans").map { AppleSong.Voice(it.number("startInMilliseconds") / 1000, it.number("endInMilliseconds") / 1000, it["strength"] as String) }
            val window = case["window"] as Map<*, *>
            val got = AppleTimes.voice(voices, case.number("offsetSec"), window.number("startSec"), window.number("lengthSec"))
            val want = case["expect"] as Map<*, *>
            assertEquals(want.number("fps"), got.fps)
            assertEquals(want.number("length").toInt(), got.curve.size)
            for (at in want["at"] as List<*>) (at as List<*>).map { (it as Number).toDouble() }.let { (t, v) -> assertEquals(v, got.curve[halfUp(t * 10)].toDouble(), 1e-6, "at $t") }
        }
    }

    /** A copy 137 ms later than Apple's: the envelope finds it within a few ms. */
    @Test
    fun onSamples() {
        val rate = 22_050
        val beats = DoubleArray(300) { 0.4 + it * 0.487 }
        val envelope = OnsetEnvelope(rate)
        val x = FloatArray(150 * rate)
        for (b in beats) for (i in 0 until rate / 10) {
            val at = ((b + 0.137) * rate).toInt() + i
            if (at < x.size) x[at] += (0.6 * sin(2 * PI * 90 * i / rate) * exp(-i / (0.03 * rate))).toFloat()
        }
        x.forEach(envelope::push)
        val got = AppleTimes.check(AppleSong("1", 149.9, beats, DoubleArray(0), null, null, null), envelope.finish(), 150.0)
        println("APPLE offset ${got.offsetSec} (true 0.137): ${got.why}")
        assertEquals(0.137, assertNotNull(got.offsetSec), 0.012)
    }
}
