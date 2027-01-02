/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.match

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.spotify.DAY_MS
import org.simpmusic.fork.spotify.TestTime
import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.model.YouTubeSong
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class MatchingTest {
    private fun judge(title: String, seconds: Int, vararg results: YouTubeSong, artist: String = "Artist") =
        MatchJudge.judge(Recording("wanted", title, listOf(artist), seconds * 1000L), results.map { it.recording() })

    @Test
    fun `text is compared without case, accents and punctuation, but keeps other scripts`() {
        assertEquals("acdc", plainText("AC/DC"))
        assertEquals("dont stop", plainText("Don’t  Stop!"))
        assertEquals("simarik", plainText("Şımarık"))
        assertEquals("beyonce and jay z", plainText("Beyoncé & Jay Z"))
        assertEquals("夜に駆ける", plainText("夜に駆ける"))
        assertNotEquals(plainText("कि"), plainText("की"))
    }

    @Test
    fun `one key per song, another for another version`() {
        assertEquals(SongKey.of("Song", "Artist"), SongKey.of("Song (feat. X) - Remastered 2011", "The Artist feat. X"))
        assertEquals(SongKey.of("Song", "Artist"), SongKey.of("SONG (Official Video)", "Artist - Topic"))
        assertNotEquals(SongKey.of("Song", "Artist"), SongKey.of("Song (Live)", "Artist"))
        assertEquals(SongKey.of("Song - Live", "Artist"), SongKey.of("Song (Live)", "Artist"))
        assertEquals(emptySet(), SongTitle("Live Forever").versions)
    }

    @Test
    fun `parts of a song are songs of their own`() {
        assertNotEquals(SongKey.of("Saga (Part 1)", "Artist"), SongKey.of("Saga (Part 2)", "Artist"))
        assertNotEquals(SongKey.of("Saga (Part I)", "Artist"), SongKey.of("Saga (Part II)", "Artist"))
        assertNotEquals(SongKey.of("Saga", "Artist"), SongKey.of("Saga (Part 2)", "Artist"))
        assertEquals(SongKey.of("Saga (Part 1)", "Artist"), SongKey.of("Saga - Pt. 1", "Artist"))
        assertEquals("saga|artist|", SongKey.withoutNotes(SongKey.of("Saga (Part 1)", "Artist")))
        assertEquals(SongKey.of("Saga", "Artist"), SongKey.of("Saga - 2011 Remaster", "Artist"))
        assertEquals(Certainty.Unsure, judge("Saga (Part 1)", 200, youtubeSong("p", "Saga (Part 2)")).certainty)
        assertEquals(Certainty.Sure, judge("Saga (Part 1)", 200, youtubeSong("p", "Saga (Part 1)")).certainty)
    }

    @Test
    fun `a choice saved under the shorter key of an earlier version goes on`(): Unit = runBlocking {
        val mine = youtubeSong("mine", "Something else")
        store.put(listOf(SongMatch("saga|artist|", "Saga (Part 1)", listOf("Artist"), certainty = Certainty.Sure, song = mine, chosenByUser = true)))
        matcher.remember(listOf("Saga (Part 1)", "Saga (Part 2)").map { alpha.copy(uri = it, title = it) })
        assertEquals(mine, store.rows.getValue(SongKey.of("Saga (Part 1)", "Artist")).song)
        assertEquals(Certainty.Pending, store.rows.getValue(SongKey.of("Saga (Part 2)", "Artist")).certainty)
    }

    @Test
    fun `sure within three seconds, unsure beyond`() {
        assertEquals(Certainty.Sure, judge("Alpha", 200, youtubeSong("a", "Alpha", seconds = 203)).certainty)
        assertEquals(Certainty.Unsure, judge("Alpha", 200, youtubeSong("a", "Alpha", seconds = 208)).certainty)
    }

    @Test
    fun `the closest length wins over the search order`() {
        val verdict = judge("Alpha", 200, youtubeSong("far", "Alpha", seconds = 240), youtubeSong("near", "Alpha", seconds = 201))
        assertEquals("near", verdict.best?.id)
    }

    @Test
    fun `knock-offs, other artists and videos are never sure`() {
        assertEquals(Certainty.None, judge("Alpha", 200, youtubeSong("k", "Alpha (Karaoke Version)", "Sing King")).certainty)
        assertEquals(Certainty.Unsure, judge("Alpha", 200, youtubeSong("o", "Alpha", "Somebody")).certainty)
        assertEquals(Certainty.Unsure, judge("Alpha", 200, youtubeSong("v", "Alpha", isVideo = true)).certainty)
        assertEquals(Certainty.Unsure, judge("Alpha", 200, youtubeSong("l", "Alpha (Live)")).certainty)
        // "Drake" is not "Drake Bell".
        assertEquals(Certainty.Unsure, judge("Alpha", 200, youtubeSong("d", "Alpha", "Drake Bell"), artist = "Drake").certainty)
    }

    @Test
    fun `remasters of different years are different recordings`() {
        val found = youtubeSong("h", "Hey Jude (Remastered 2009)", "The Beatles", 425)
        assertEquals(Certainty.Unsure, judge("Hey Jude - Remastered 2015", 425, found, artist = "The Beatles").certainty)
        assertEquals(Certainty.Sure, judge("Hey Jude", 425, found, artist = "Beatles").certainty)
    }

    @Test
    fun `without a length the first plain fit is sure, one with unknown notes is not`() {
        assertEquals(Certainty.Sure, judge("Alpha", 0, youtubeSong("a", "Alpha")).certainty)
        assertEquals(Certainty.Unsure, judge("Alpha", 0, youtubeSong("a", "Alpha (Zebra)")).certainty)
    }

    // The matcher with its memory

    private val clock = TestTime()
    private val store = TestMatchStore()
    private val search = TestSearch(youtubeSong("a", "Alpha"))
    private val matcher = SongMatcher(store, search, clock.time)
    private val alpha = SpotifySong("spotify:track:a", "Alpha", listOf("Artist"), durationMs = 200_000)
    private val key = SongKey.of(alpha)

    private fun find() = runBlocking {
        matcher.remember(listOf(alpha))
        matcher.findDue(listOf(key), 10)
        store.rows.getValue(key)
    }

    @Test
    fun `a song is looked up once`() {
        assertEquals("a", find().song?.videoId)
        find()
        assertEquals(listOf("Alpha Artist"), search.asked)
    }

    @Test
    fun `not found is asked again after a week, or once Spotify says more`(): Unit = runBlocking {
        search.songs.clear()
        assertEquals(Certainty.None, find().certainty)
        find()
        assertEquals(1, search.asked.size)
        clock.nowMs += 7 * DAY_MS
        find()
        assertEquals(2, search.asked.size)

        matcher.remember(listOf(alpha.copy(isrc = "USABC1234567")))
        assertEquals(Certainty.Pending, store.rows.getValue(key).certainty)
    }

    @Test
    fun `a failed search is not an answer`() {
        search.failure = IOException("offline")
        assertFailsWith<IOException> { find() }
        assertEquals(Certainty.Pending, store.rows.getValue(key).certainty)
    }

    @Test
    fun `the user's choice stays`(): Unit = runBlocking {
        find()
        matcher.choose(key, youtubeSong("mine", "Alpha 2"))
        matcher.remember(listOf(alpha.copy(isrc = "USABC1234567")))
        assertEquals("mine", find().song?.videoId)

        matcher.choose(key, null)
        clock.nowMs += 30 * DAY_MS
        assertNull(find().song)
        assertEquals(1, search.asked.size)
    }

    @Test
    fun `a song that another lookup found meanwhile is not searched again`(): Unit = runBlocking {
        val beta = alpha.copy(uri = "spotify:track:b", title = "Beta")
        val second = SongKey.of(beta)
        matcher.remember(listOf(alpha, beta))
        val told = ArrayList<SongMatch>()
        val count = matcher.findDue(listOf(key, second), 10) { match ->
            if (told.isEmpty()) {
                store.put(listOf(store.rows.getValue(second).copy(certainty = Certainty.Sure, song = youtubeSong("b", "Beta"))))
            }
            told += match
        }
        assertEquals(2, count)
        assertEquals(listOf("a", "b"), told.map { it.song?.videoId })
        assertEquals(listOf("Alpha Artist"), search.asked)
        assertEquals(emptyList(), clock.waits)
    }

    @Test
    fun `a song on two pages of a list gets its match in both rows`(): Unit = runBlocking {
        val shown = matcher.matched(flowOf(listOf(alpha), listOf(alpha.copy(uri = "spotify:track:again")))).toList()
        assertEquals(listOf(1, 2, 2), shown.map { it.size })
        assertEquals(listOf("a", "a"), shown.last().map { it.match?.song?.videoId })
        assertEquals(1, search.asked.size)
    }

    @Test
    fun `another guest only wins when there is nothing else`() {
        val plain = youtubeSong("plain", "Alpha", seconds = 202)
        val guest = youtubeSong("guest", "Alpha (feat. Beta)", seconds = 200)
        assertEquals("plain", judge("Alpha", 200, guest, plain).best?.id)
        assertEquals("guest", judge("Alpha (feat. Beta)", 200, plain, guest).best?.id)
        assertEquals("plain", judge("Alpha", 0, guest, plain).best?.id)
        assertEquals("guest", judge("Alpha", 200, guest).best?.id)
        val many = youtubeSong("many", "Alpha (feat. Beta, Gamma, & Delta)", seconds = 200)
        val all = Recording("wanted", "Alpha", listOf("Artist", "Beta", "Gamma", "Delta"), 200_000)
        assertEquals("many", MatchJudge.judge(all, listOf(youtubeSong("plain", "Alpha", seconds = 201), many).map { it.recording() }).best?.id)
        // A length that fits says more than the guests do.
        assertEquals("guest", judge("Alpha", 200, guest, youtubeSong("long", "Alpha", seconds = 260)).best?.id)
        // Credited as an artist, a guest is none.
        val wanted = Recording("wanted", "Alpha", listOf("Artist", "Beta"), 200_000)
        assertEquals("guest", MatchJudge.judge(wanted, listOf(guest, plain).map { it.recording() }).best?.id)
    }
}
