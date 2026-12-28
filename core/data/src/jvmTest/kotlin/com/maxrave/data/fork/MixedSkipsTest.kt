/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.model.mediaService.SponsorSkipSegments
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionStudio
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MixedSkipsTest {
    private var automix = true
    private var heard: SongPair? = null
    private val ends = HashMap<String, Double?>()
    private val studio =
        Proxy.newProxyInstance(TransitionStudio::class.java.classLoader, arrayOf(TransitionStudio::class.java)) { _, method, _ ->
            check(method.name == "heard") { method.name }
            heard
        } as TransitionStudio
    private var mixedLater: String? = null
    private val skips = MixedSkips({ studio.takeIf { automix } }, { id, sec -> ends[id] = sec }, { it == mixedLater })

    private fun part(from: Double, to: Double, length: Double = 200.0, category: String = "music_offtopic") =
        SponsorSkipSegments("skip", category, "", 0, listOf(from, to), "$from", length, 1)

    /** Plays [id] from [from] to [to] in steps of a tenth, and says where a skip was allowed first. */
    private fun play(id: String, from: Double, to: Double, vararg parts: SponsorSkipSegments): Double? {
        var first: Double? = null
        for (i in 0..((to - from) * 10).toInt()) {
            val at = from + i / 10.0
            if (skips.maySkip(id, (at / 2).toFloat(), 200_000, parts.toList()) && first == null) first = at
        }
        return first
    }

    @Test
    fun `without Automix SimpMusic skips as it always did`() {
        automix = false
        assertEquals(100.0, play("a", 100.0, 101.0, part(90.0, 120.0), part(180.0, 200.0)))
        assertTrue(ends.isEmpty())
    }

    @Test
    fun `a skip waits for a second of steady play`() {
        assertEquals(101.0, play("a", 100.0, 102.0, part(90.0, 120.0))!!, 0.11)
        assertEquals(151.0, play("a", 150.0, 152.0, part(140.0, 160.0))!!, 0.11)
    }

    @Test
    fun `nothing is skipped in a mix nor where it brought the song in`() {
        val intro = part(0.0, 30.0)
        val middle = part(100.0, 120.0)
        play("a", 100.0, 110.0)
        heard = SongPair("a", "b")
        assertNull(play("a", 110.0, 120.0, part(90.0, 130.0)))
        assertNull(play("b", 10.0, 20.0, intro))
        heard = null
        assertNull(play("b", 20.0, 29.9, intro, middle))
        assertEquals(100.0, play("b", 100.0, 105.0, intro, middle)!!, 1.2)
        // started over, it plays by itself
        assertEquals(1.0, play("b", 0.0, 5.0, intro, middle)!!, 0.11)
    }

    @Test
    fun `the parts may come after the mix`() {
        play("a", 100.0, 110.0)
        heard = SongPair("a", "b")
        play("b", 10.0, 12.0)
        heard = null
        for (i in 0..20) assertTrue(skips.maySkip("b", 6f + i / 20f, 200_000, null) || i < 11)
        assertNull(play("b", 14.1, 29.9, part(0.0, 30.0)))
    }

    @Test
    fun `Next in a mix leaves the song after it alone`() {
        heard = SongPair("a", "b")
        play("b", 10.0, 12.0)
        heard = null
        assertEquals(11.0, play("c", 10.0, 15.0, part(0.0, 30.0))!!, 0.11)
    }

    @Test
    fun `a mix that was given up leaves nothing alone`() {
        play("a", 100.0, 110.0)
        heard = SongPair("a", "b")
        play("a", 110.0, 112.0)
        heard = null
        play("a", 112.0, 115.0)
        assertEquals(11.0, play("b", 10.0, 15.0, part(0.0, 30.0))!!, 0.11)
    }

    @Test
    fun `a mix placed in the last part is not jumped over`() {
        val last = part(170.0, 200.0)
        mixedLater = "a"
        assertNull(play("a", 170.0, 180.0, last))
        mixedLater = null
        assertEquals(180.0, play("a", 180.0, 182.0, last)!!, 0.11)
    }

    @Test
    fun `a part at the end is where the song ends`() {
        play("a", 10.0, 11.0, part(5.0, 20.0), part(170.0, 199.0))
        assertEquals(170.0, ends["a"])
        play("a", 11.0, 12.0)
        assertNull(ends["a"])
        play("b", 10.0, 11.0, part(140.0, 170.0, length = 170.0))
        assertNull(ends["b"], "the parts of a song of another length")
        play("c", 10.0, 11.0, part(150.0, 180.0))
        assertNull(ends["c"], "music comes after it")
    }

    @Test
    fun `an end told from the last song's parts is taken back`() {
        play("a", 10.0, 11.0, part(170.0, 200.0))
        // the next song is there already, its length and parts not yet; then none are found for it
        skips.maySkip("b", 5f, 200_000, listOf(part(170.0, 200.0)))
        assertEquals(170.0, ends["b"])
        skips.maySkip("b", 0.1f, 200_000, null)
        assertNull(ends["b"])
    }

    @Test
    fun `only what the user lets skip counts`() {
        val all = listOf(part(0.0, 0.5), part(10.0, 20.0), part(170.0, 200.0, category = "outro"))
        assertEquals(listOf(all[1]), skips.parts(all, setOf("music_offtopic")))
        assertEquals(emptyList(), skips.parts(all, null))
        assertNull(skips.parts(null, setOf("outro")))
        assertFalse(skips.parts(all, setOf("outro")).isNullOrEmpty())
    }
}
