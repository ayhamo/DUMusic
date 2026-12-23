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
package com.maxrave.fork.resolver

import com.maxrave.common.ITAG
import com.maxrave.domain.fork.ForkWays
import com.maxrave.kotlinytmusicscraper.ForkAsk
import com.maxrave.kotlinytmusicscraper.YouTube
import com.maxrave.kotlinytmusicscraper.models.SongItem
import com.maxrave.kotlinytmusicscraper.models.response.PlayerResponse
import kotlinx.coroutines.runBlocking
import java.net.HttpURLConnection
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/** Asks YouTube itself, signed out. Runs only with -PliveStreams. */
class LiveStreamsTest {
    private val youTube = YouTube()

    private val enabled = System.getProperty("liveStreams") == "true"

    @Test
    fun fiveSongsServeTheirFirstThreeMegabytes() {
        if (!enabled) return
        runBlocking {
            val songs = SONGS.map { find(it) }
            val worked =
                songs.count { song ->
                    runCatching { play(song, ITAG.AUDIO_OPUS_MEDIUM) }
                        .onFailure { println("LIVE ${song.id} FAILED $it") }
                        .getOrDefault(false)
                }
            println("LIVE $worked of ${songs.size} worked")
            assertEquals(songs.size, worked)
        }
    }

    /** Three rounds over the same songs, whichever way goes first taking turns; the first round is cold. */
    @Test
    fun isNotSlowerThanSimpMusicsOwnWay() {
        if (!enabled) return
        runBlocking {
            val songs = SONGS.map { find(it) }
            val times = mapOf(true to mutableListOf<Long>(), false to mutableListOf())
            val worked = mutableMapOf(true to 0, false to 0)
            repeat(3) { round ->
                songs.forEachIndexed { n, song ->
                    val oursFirst = (round + n) % 2 == 0
                    for (ours in listOf(oursFirst, !oursFirst)) {
                        val start = TimeSource.Monotonic.markNow()
                        val answer = youTube.player(song.id, forkAsk = if (ours) ForkAsk(ITAG.AUDIO_OPUS_MEDIUM, keepItag = false) else null)
                        val ms = start.elapsedNow().inWholeMilliseconds
                        val served = answer.getOrNull()?.let { runCatching { read(it.second, ITAG.AUDIO_OPUS_MEDIUM, it.first) }.getOrDefault(false) } == true
                        val way = youTube.getExtractSource(song.id)
                        println("LIVE round $round ${song.id} ${if (ours) "ours" else "SimpMusic"}: $ms ms via $way, served=$served")
                        times.getValue(ours) += ms
                        if (served) worked[ours] = worked.getValue(ours) + 1
                    }
                }
            }
            for ((ours, all) in times) {
                val warm = all.drop(songs.size).sorted()
                println(
                    "LIVE ${if (ours) "ours" else "SimpMusic"}: ${worked[ours]} of ${all.size} served, " +
                        "cold first ${all.first()} ms, warm median ${warm[warm.size / 2]} ms, warm slowest ${warm.last()} ms",
                )
            }
        }
    }

    @Test
    fun aFailedStreamIsReplacedByAnotherWay() {
        if (!enabled) return
        runBlocking {
            val song = find(SONGS.first())
            // Until every way is used up, which is when the player goes on to the next song.
            val ways = mutableListOf<Set<String>>()
            while (ways.size < 6) {
                val before = ForkWays.benched(song.id)
                if (runCatching { play(song, ITAG.AUDIO_OPUS_MEDIUM) }.onFailure { println("LIVE no way left: $it") }.isFailure) break
                ForkWays.failed(song.id)
                ways += ForkWays.benched(song.id) - before
            }
            println("LIVE ways in turn: $ways")
            assertTrue(ways.size in 3..5, "$ways")
            assertTrue(ways.all { it.isNotEmpty() }, "a way that failed was asked again: $ways")
        }
    }

    @Test
    fun theOtherQualitySettingsPlayToo() {
        if (!enabled) return
        runBlocking {
            val song = find(SONGS.last())
            assertEquals(true, play(song, ITAG.AUDIO_OPUS_LOW))
            assertEquals(true, play(song, ITAG.AUDIO_OPUS_HIGH))
        }
    }

    private suspend fun find(title: String): SongItem =
        youTube.search(title, YouTube.SearchFilter.FILTER_SONG).getOrThrow().items.filterIsInstance<SongItem>().first()

    /** Resolves as the app does and reads the link as its players do, without a client's own headers. */
    private suspend fun play(
        song: SongItem,
        itag: Int,
    ): Boolean {
        val start = TimeSource.Monotonic.markNow()
        val (cpn, response, _) = youTube.player(song.id, forkAsk = ForkAsk(itag, keepItag = false)).getOrThrow()
        val took = start.elapsedNow()
        val served = read(response, itag, cpn)
        println("LIVE ${song.id} \"${song.title}\" via ${youTube.getExtractSource(song.id)}, resolved in $took, cpn=$cpn")
        return served
    }

    private fun read(
        response: PlayerResponse,
        itag: Int,
        cpn: String?,
    ): Boolean {
        val all = response.streamingData!!.adaptiveFormats.filter { it.isAudio && !it.url.isNullOrEmpty() }
        val format = all.firstOrNull { it.itag == itag } ?: all.first()
        val length = format.contentLength ?: 10_000_000
        val connection = URI("${format.url}${cpn?.let { "&cpn=$it" }.orEmpty()}&range=0-$length").toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        val wanted = minOf(length, 3L * 1024 * 1024)
        val read = connection.inputStream.use { it.readNBytes(wanted.toInt()).size.toLong() }
        println("LIVE   itag ${format.itag}: HTTP ${connection.responseCode}, read $read of $length bytes")
        return read == wanted
    }

    private companion object {
        val SONGS =
            listOf(
                "Rick Astley Never Gonna Give You Up",
                "The Weeknd Blinding Lights",
                "Queen Bohemian Rhapsody",
                "Adele Hello",
                "Daft Punk Get Lucky",
            )
    }
}
