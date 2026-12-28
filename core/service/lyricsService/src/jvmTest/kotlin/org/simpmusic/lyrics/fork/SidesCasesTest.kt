/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

import com.maxrave.domain.data.model.metadata.LineSide
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import org.junit.Assume
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The `sides` cases shared with our other players (`lyrics-cases.json`). The other groups run in fork/sources. */
class SidesCasesTest {
    @Test
    fun sharedCases() {
        val folder = System.getenv("RULEBOOK_SPEC")
        Assume.assumeTrue("no rulebook (-PrulebookSpec=<folder>)", folder != null)
        val groups = Json.parseToJsonElement(File(folder, "lyrics/lyrics-cases.json").readText()) as JsonObject
        val cases = (groups["sides"] as JsonArray).map { it as JsonObject }
        // This app has no switch that turns sides off.
        val ours = cases.filter { ((it["input"] as JsonObject)["respect"] as? JsonPrimitive)?.boolean != false }
        assertTrue(ours.isNotEmpty(), "no cases were run")
        for (case in ours) {
            val input = case["input"] as JsonObject
            val types = input["agents"] as? JsonObject
            val singers =
                (input["lines"] as JsonArray).map { (it as JsonPrimitive).contentOrNull }.map { id ->
                    val type = (types?.get(id.orEmpty()) as? JsonPrimitive)?.content
                    id?.let { if (type == null) Singer(it) else Singer(it, SingerType.valueOf(type.uppercase())) }
                }
            // A line without a singer keeps the view's own place, which the cases call the centre.
            val got = assignSides(singers).map { (it ?: LineSide.CENTER).name.lowercase() }
            assertEquals((case["expect"] as JsonArray).map { (it as JsonPrimitive).content }, got, (case["name"] as? JsonPrimitive)?.contentOrNull)
        }
        println("sides cases: ${ours.size} passed, ${cases.size - ours.size} not ours")
    }
}
