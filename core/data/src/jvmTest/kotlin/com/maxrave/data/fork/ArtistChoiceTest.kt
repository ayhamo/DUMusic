/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ArtistChoiceTest {
    private val nirvanas = listOf(ArtistCandidate("grunge", "Nirvana"), ArtistCandidate("sixties", "NIRVANA"))
    private val asked = ArrayList<String>()

    private fun choose(
        name: String,
        known: List<String>,
        candidates: List<ArtistCandidate>,
        titles: Map<String, List<String>> = emptyMap(),
    ): String? =
        runBlocking {
            chooseArtist(name, known, candidates) { id ->
                asked += id
                titles.getValue(id)
            }
        }

    @Test
    fun `another name is never taken`() {
        assertNull(choose("Low", listOf("Words"), listOf(ArtistCandidate("a", "Flo Rida"), ArtistCandidate("b", "Lower"))))
        assertNull(choose("Low", emptyList(), emptyList()))
        assertNull(choose("Low", emptyList(), listOf(ArtistCandidate("a", null))))
    }

    @Test
    fun `the only artist of that name needs no comparing`() {
        assertEquals("b", choose("AC/DC", emptyList(), listOf(ArtistCandidate("a", "DC"), ArtistCandidate("b", "ac dc"))))
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `songs and albums tell artists of the same name apart`() {
        val titles =
            mapOf(
                "grunge" to listOf("Come as You Are", "Nevermind (Remastered)"),
                "sixties" to listOf("Rainbow Chaser", "All of Us"),
            )
        assertEquals("sixties", choose("Nirvana", listOf("Rainbow Chaser (Mono)", "Pentecost Hotel"), nirvanas, titles))
        assertEquals("grunge", choose("Nirvana", listOf("Nevermind [Deluxe]", "Come As You Are - Live"), nirvanas, titles))
    }

    @Test
    fun `without a clear winner there is none`() {
        val titles = mapOf("grunge" to listOf("Hello"), "sixties" to listOf("Hello"))
        assertNull(choose("Nirvana", listOf("Hello"), nirvanas, titles))
        assertNull(choose("Nirvana", listOf("Something else"), nirvanas, titles))
        assertNull(choose("Nirvana", emptyList(), nirvanas, titles))
    }

    @Test
    fun `artists of the same name are looked up together`() {
        var now = 0
        var most = 0
        runBlocking {
            chooseArtist("Nirvana", listOf("Hello"), nirvanas) {
                most = maxOf(most, ++now)
                delay(50)
                now--
                emptyList()
            }
        }
        assertEquals(2, most)
    }

    @Test
    fun `a failed look is not an answer`() {
        assertFailsWith<IllegalStateException> {
            runBlocking { chooseArtist("Nirvana", listOf("Hello"), nirvanas) { error("offline") } }
        }
    }
}
