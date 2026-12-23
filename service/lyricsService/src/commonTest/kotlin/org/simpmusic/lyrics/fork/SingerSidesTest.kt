/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

import com.maxrave.domain.data.model.metadata.LineSide
import com.maxrave.domain.data.model.metadata.LineSide.CENTER
import com.maxrave.domain.data.model.metadata.LineSide.LEFT
import com.maxrave.domain.data.model.metadata.LineSide.RIGHT
import org.simpmusic.lyrics.parser.parseRichSyncLyrics
import org.simpmusic.lyrics.parser.parseTtmlLyrics
import kotlin.test.Test
import kotlin.test.assertEquals

class SingerSidesTest {
    private fun sides(vararg ids: String?) = assignSides(ids.map { id -> id?.let { Singer(it) } })

    private fun ttmlSides(ttml: String): List<LineSide?> = parseTtmlLyrics(ttml).lyrics?.lines.orEmpty().map { it.side }

    @Test
    fun theSideChangesWithTheSinger() {
        assertEquals(listOf<LineSide?>(LEFT, RIGHT, LEFT, CENTER, RIGHT), sides("v1", "v2", "v1", "v1000", "v2"))
        assertEquals(listOf<LineSide?>(RIGHT, RIGHT, LEFT), sides("v2000", "v2000", "v1"))
        assertEquals(listOf(CENTER, LEFT, CENTER, null), sides("g1", "v1", "g1", null))
    }

    @Test
    fun aSongMostlyOnTheRightIsTurnedAround() {
        assertEquals(listOf<LineSide?>(LEFT, LEFT, LEFT), sides("o1", "o1", "o1"))
    }

    @Test
    fun marksInRichSyncGiveSides() {
        val lines = parseRichSyncLyrics("[00:01.00]v1: <00:01.00>one\n[00:02.00]v2: <00:02.00>two\n[00:03.00]<00:03.00>three").lyrics?.lines.orEmpty()
        assertEquals(listOf("<00:01.00>one", "<00:02.00>two", "<00:03.00>three"), lines.map { it.words })
        assertEquals(listOf(LEFT, RIGHT, null), lines.map { it.side })
    }

    @Test
    fun oneSingerLeavesTheSongAsItIs() {
        val marked = parseRichSyncLyrics("[00:01.00]v1: <00:01.00>one\n[00:02.00]v1: <00:02.00>two").lyrics?.lines.orEmpty()
        assertEquals(listOf(null, null), marked.map { it.side })
        val withChoir = """<tt><body><div><p begin="1.0" end="2.0" ttm:agent="v1">a</p><p begin="3.0" end="4.0" ttm:agent="v1000">b</p></div></body></tt>"""
        assertEquals(listOf(null, null), ttmlSides(withChoir))
    }

    @Test
    fun ttmlAgentsComeFromTheLineOrWhatIsAroundIt() {
        val ttml =
            """<tt><head><metadata><ttm:agent type="person" xml:id="v1"/><ttm:agent type="person" xml:id="v2"/>""" +
                """<ttm:agent type="group" xml:id="v3"/></metadata></head><body dur="9.0" ttm:agent="v2">""" +
                """<div begin="1.0" end="3.0" ttm:agent="v1"><p begin="1.0" end="2.0">one</p><p begin="2.0" end="3.0" ttm:agent="v3">all</p></div>""" +
                """<div begin="4.0" end="5.0"><p begin="4.0" end="5.0">two</p></div></body></tt>"""
        assertEquals(listOf<LineSide?>(LEFT, CENTER, RIGHT), ttmlSides(ttml))
    }
}
