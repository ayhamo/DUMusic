/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.history

import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import org.simpmusic.fork.spotify.SpotifyJob
import org.simpmusic.fork.spotify.TestScheduler
import org.simpmusic.fork.spotify.TestTime
import org.simpmusic.fork.spotify.match.Certainty
import org.simpmusic.fork.spotify.match.SongKey
import org.simpmusic.fork.spotify.match.SongMatch
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.match.TestMatchStore
import org.simpmusic.fork.spotify.match.TestSearch
import org.simpmusic.fork.spotify.match.youtubeSong
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HistoryTest {
    private class Plays : ImportedPlayStore {
        val rows = LinkedHashMap<String, ImportedPlay>()
        var failAfter = Int.MAX_VALUE

        override suspend fun between(fromMs: Long, toMs: Long) = rows.values.filter { it.endedAtMs in fromMs..toMs }

        override suspend fun ofSong(songKey: String) = rows.values.filter { it.songKey == songKey }

        override suspend fun put(plays: List<ImportedPlay>) {
            if (failAfter-- <= 0) throw IllegalStateException("stopped")
            plays.forEach { rows[it.id] = it }
        }

        override suspend fun waitingSongs() =
            rows.values.filter { it.state == ImportedPlay.State.Waiting }.groupingBy { it.songKey }.eachCount()

        fun count(state: ImportedPlay.State) = rows.values.count { it.state == state }
    }

    private class Statistics : PlaybackHistory {
        val events = LinkedHashMap<String, PlaybackEvent>()

        override suspend fun put(events: List<PlaybackEvent>) = events.forEach { this.events[it.syncId] = it }

        override suspend fun remove(syncIds: List<String>) = syncIds.forEach { events -= it }
    }

    private val clock = TestTime()
    private val plays = Plays()
    private val statistics = Statistics()
    private val search = TestSearch(youtubeSong("va", "Alpha"), youtubeSong("vb", "Beta"))
    private val matches = TestMatchStore()
    private val matcher = SongMatcher(matches, search, clock.time)
    private val scheduler = TestScheduler()
    private val import = HistoryImport(plays, matcher, scheduler, clock.time)
    private val placer = HistoryPlacer(plays, matcher, statistics, scheduler, clock.time) { TimeZone.of("Europe/Berlin") }

    private fun extended(time: String, title: String, ms: Long = 200_000, artist: String = "Artist", end: String = "trackdone") =
        """{"ts":"${time}Z","ms_played":$ms,"master_metadata_track_name":"$title","master_metadata_album_artist_name":"$artist",""" +
            """"master_metadata_album_album_name":null,"spotify_track_uri":"spotify:track:x","reason_end":"$end","skipped":null}"""

    private fun account(time: String, title: String, ms: Long = 200_000, artist: String = "Artist") =
        """{"endTime":"$time","artistName":"$artist","trackName":"$title","msPlayed":$ms}"""

    private fun file(name: String, vararg rows: String) = DownloadFile(name) { "[${rows.joinToString(",\n")}]".byteInputStream() }

    private fun import(vararg files: DownloadFile) = runBlocking { import.import(files.toList()) }

    private val year = file(
        "Streaming_History_Audio_2024_0.json",
        extended("2024-07-01T10:00:30", "Alpha"),
        extended("2024-07-01T10:05:10", "Beta", ms = 50_000, end = "fwdbtn"),
        extended("2024-07-01T10:06:00", "Beta", ms = 1_000, end = "fwdbtn"),
        """{"ts":"2024-07-01T11:00:00Z","ms_played":1000000,"master_metadata_track_name":null,"episode_name":"A podcast"}""",
    )

    @Test
    fun `extended plays reach the statistics with their date`(): Unit = runBlocking {
        val report = import(year)
        assertEquals(ImportReport(read = 3, added = 2, alreadyThere = 0, ignored = 1, foundHistory = true), report)
        assertTrue(statistics.events.isEmpty())
        assertEquals(clock.nowMs, scheduler.planned[SpotifyJob.PlaceHistory])

        placer.run()
        val (alpha, beta) = statistics.events.values.sortedBy { it.timestamp }
        assertEquals("va", alpha.song.videoId)
        assertEquals(LocalDateTime(2024, 7, 1, 12, 0, 30), alpha.timestamp)
        assertEquals(200, alpha.listenedSecond)
        assertEquals(50, beta.listenedSecond)
        assertEquals(200, beta.durationSecond)
        assertEquals(listOf(2, 0, 0), listOf(ImportedPlay.State.Counted, ImportedPlay.State.TooShort, ImportedPlay.State.Waiting).map(plays::count))
    }

    @Test
    fun `importing the same download twice counts once`(): Unit = runBlocking {
        import(year)
        placer.run()
        val before = statistics.events.toMap()
        val again = import(year)
        assertEquals(0, again.added)
        assertEquals(2, again.alreadyThere)
        placer.run()
        assertEquals(before, statistics.events.toMap())
    }

    @Test
    fun `both kinds of download count a play once, in either order`(): Unit = runBlocking {
        // The account data credits the song's artist, the extended history the album's.
        val short = file("StreamingHistory_music_0.json", account("2024-07-01 10:00", "Alpha", artist = "Guest"), account("2024-08-01 09:00", "Beta"))
        assertEquals(3, import(short, year).added)
        assertEquals(0, import(short).added)
        assertEquals(0, import(year).added)

        plays.rows.clear()
        assertEquals(2, import(short).added)
        assertEquals(1, import(year).added)
        assertEquals(0, import(short, year).added)
    }

    @Test
    fun `a song played twice in a row stays two plays`() {
        val loop = file("Streaming_History_Audio_0.json", extended("2024-07-01T10:00:30", "Alpha", 60_000), extended("2024-07-01T10:01:31", "Alpha", 60_000))
        val same = file("StreamingHistory0.json", account("2024-07-01 10:00", "Alpha", 60_000), account("2024-07-01 10:01", "Alpha", 60_000), account("2024-07-01 10:02", "Alpha", 59_000))
        assertEquals(2, import(loop).added)
        assertEquals(1, import(same).added)
    }

    @Test
    fun `a row that is in the download twice counts once`() {
        val row = extended("2024-07-01T10:00:30", "Alpha")
        assertEquals(1, import(file("endsong_0.json", row, row)).added)
    }

    @Test
    fun `a stopped import can be started over`(): Unit = runBlocking {
        val rows = (0 until 1200).map { extended("2024-07-%02dT%02d:%02d:00".format(1 + it / 600, it / 60 % 10, it % 60), "Alpha", 200_000L + it) }
        val big = file("Streaming_History_Audio_0.json", *rows.toTypedArray())
        plays.failAfter = 1
        assertFailsWith<IllegalStateException> { import(big) }
        assertEquals(500, plays.rows.size)
        plays.failAfter = Int.MAX_VALUE
        assertEquals(700, import(big).added)
        assertEquals(1200, plays.rows.size)
    }

    @Test
    fun `a zip is known by its content, and other files in it are left alone`() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            fun add(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            add("Spotify Account Data/StreamingHistory_music_0.json", "\uFEFF[${account("2024-08-01 09:00", "Beta")}]")
            add("Spotify Account Data/StreamingHistory_podcast_0.json", "[${account("2024-08-01 09:00", "Podcast")}]")
            add("Spotify Account Data/StreamingHistory_music_1.json", "")
            add("Spotify Account Data/Identity.json", "{}")
            add("Extended/Streaming_History_Video_2024.json", "[${extended("2024-07-01T10:00:30", "Clip")}]")
            add("Extended/Streaming_History_Audio_2024.json", "[${extended("2024-07-01T10:00:30", "Alpha")}]")
        }
        val report = import(DownloadFile("document") { bytes.toByteArray().inputStream() })
        assertEquals(2, report.added)
        assertEquals(listOf("StreamingHistory_music_1.json"), report.damagedFiles)
    }

    @Test
    fun `a file cut short gives what came before`() {
        val text = "[${extended("2024-07-01T10:00:30", "Alpha")},${extended("2024-07-01T10:05:00", "Beta")}]"
        val report = import(DownloadFile("endsong_0.json") { text.dropLast(60).byteInputStream() })
        assertEquals(1, report.added)
        assertEquals(listOf("endsong_0.json"), report.damagedFiles)
        assertFalse(import(DownloadFile("Userdata.json") { "{}".byteInputStream() }).foundHistory)
    }

    @Test
    fun `plays SimpMusic would not count are kept apart`(): Unit = runBlocking {
        import(file("StreamingHistory0.json", account("2024-08-01 09:00", "Beta", 39_000), account("2024-08-01 09:10", "Beta", 40_000), account("2024-08-01 09:20", "Beta", 160_000)))
        placer.run()
        assertEquals(listOf(40L, 200L), statistics.events.values.sortedBy { it.timestamp }.map { it.listenedSecond })
        assertEquals(1, plays.count(ImportedPlay.State.TooShort))
    }

    @Test
    fun `unmatched plays are kept, reported, and placed once the user picks a song`(): Unit = runBlocking {
        val unknown = file("StreamingHistory0.json", account("2024-08-01 09:00", "Zeta"), account("2024-08-02 09:00", "Zeta"))
        import(unknown)
        placer.run()
        val unplaced = placer.unplaced().single()
        assertEquals("Zeta", unplaced.match.title)
        assertEquals(2, unplaced.plays)
        assertEquals(2, plays.count(ImportedPlay.State.Waiting))

        placer.moveTo(unplaced.match.key, youtubeSong("vz", "Zeta?"))
        assertEquals(listOf("vz", "vz"), statistics.events.values.map { it.song.videoId })
        assertTrue(placer.unplaced().isEmpty())
    }

    @Test
    fun `only songs that were looked up in vain are unplaced, the most played first and then by key`(): Unit = runBlocking {
        fun song(key: String, certainty: Certainty, waiting: Int) {
            matches.rows[key] = SongMatch(key, key, listOf("Artist"), certainty = certainty)
            repeat(waiting) { plays.rows["$key$it"] = ImportedPlay("$key$it", key, key, endedAtMs = 0, playedMs = 200_000, toTheSecond = true) }
        }
        song("pending", Certainty.Pending, 9)
        song("sure", Certainty.Sure, 9)
        song("b", Certainty.Unsure, 2)
        song("a", Certainty.None, 2)
        song("c", Certainty.Unsure, 3)
        song("only in a playlist", Certainty.None, 0)
        assertEquals(listOf("c" to 3, "a" to 2, "b" to 2), placer.unplaced().map { it.match.key to it.plays })
        assertEquals(0, matches.reads)
    }

    /** An imported play is known again by its id. Another id would count every play a second time. */
    @Test
    fun `the id of a play never changes`() {
        import(file("endsong_0.json", extended("2023-11-14T22:13:20", "Alpha"), extended("2023-11-14T22:13:20", "Alpha", 200_004)))
        assertEquals(listOf("spotify-8ed6103d12cc6310fd6fa4bc4e1fa337", "spotify-3a245a0fe936274a62f7601344ec0a5b"), plays.rows.keys.toList())
    }

    @Test
    fun `a song played often is noted once per import, and its length at the end`() {
        val rows = (0 until 1200).map { extended("2024-07-01T%02d:%02d:00".format(it / 60, it % 60), "Alpha") }
        assertEquals(1200, import(file("endsong_0.json", *rows.toTypedArray())).added)
        assertEquals(3, matches.reads) // under its key and the key of an earlier version, and again for the length
        assertEquals(200_000L, matches.rows.values.single().atLeastMs)
    }

    @Test
    fun `a correction moves plays that were counted already`(): Unit = runBlocking {
        import(year)
        placer.run()
        val key = SongKey.of("Alpha", "Artist")
        placer.moveTo(key, youtubeSong("other", "Alpha"))
        assertEquals(setOf("other", "vb"), statistics.events.values.map { it.song.videoId }.toSet())
        assertEquals(2, statistics.events.size)

        placer.moveTo(key, null)
        placer.run()
        assertEquals(listOf("vb"), statistics.events.values.map { it.song.videoId })
        assertEquals(1, plays.count(ImportedPlay.State.Waiting))
    }

    @Test
    fun `songs are placed a few per run, the most played first, and a failed search is retried later`(): Unit = runBlocking {
        import(file("StreamingHistory0.json", account("2024-08-01 09:00", "Alpha"), account("2024-08-01 09:10", "Beta"), account("2024-08-01 09:20", "Beta")))
        placer.run(songs = 1)
        assertEquals(setOf("vb"), statistics.events.values.map { it.song.videoId }.toSet())
        assertEquals(clock.nowMs + 60_000, scheduler.planned[SpotifyJob.PlaceHistory])

        search.failure = IOException("offline")
        assertFailsWith<IOException> { placer.run() }
        assertEquals(clock.nowMs + 15 * 60_000, scheduler.planned[SpotifyJob.PlaceHistory])
        search.failure = null
        placer.run()
        assertEquals(3, statistics.events.size)
    }
}
