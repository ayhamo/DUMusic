/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import com.maxrave.domain.data.entities.LyricsEntity
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.canvas.CanvasResult
import com.maxrave.domain.data.model.metadata.Line
import com.maxrave.domain.data.player.AppOnScreen
import com.maxrave.domain.fork.FailedClips
import com.maxrave.domain.fork.NO_CANVAS
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.CacheRepository
import com.maxrave.domain.repository.LyricsCanvasRepository
import com.maxrave.domain.utils.Resource
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import java.lang.reflect.Proxy
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SongCanvasTest {
    private val stored = mutableMapOf<String, String>()
    private var apple: Resource<CanvasResult> = Resource.Error(NO_CANVAS)
    private var spotifyCanvas = false
    private var spotify: Resource<CanvasResult> = Resource.Error(NO_CANVAS)
    private var lyrics: LyricsEntity? = null
    private var asked = 0

    private inline fun <reified T> fake(crossinline answer: (name: String, args: List<Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf<Class<*>>(T::class.java)) { _, method, args ->
            answer(method.name, args.orEmpty().toList())
        } as T

    private val store =
        fake<DataStoreManager> { name, args ->
            when (name) {
                "getString" -> flow { emit(stored[args[0]]) }
                "putString" -> stored.set(args[0] as String, args[1] as String)
                "getAmAnimatedArtwork" -> flowOf("TRUE")
                "getSpotifyCanvas" -> flow { emit(if (spotifyCanvas) "TRUE" else "FALSE") }
                "getSpdc" -> flow { emit(if (spotifyCanvas) "signed in" else "") }
                else -> error(name)
            }
        }
    private val repository =
        fake<LyricsCanvasRepository> { name, _ ->
            when (name) {
                "getAMAnimatedArtwork" -> flowOf(apple).also { asked++ }
                "getCanvas" -> flowOf(spotify)
                "getSavedLyrics" -> flowOf(lyrics)
                else -> Unit
            }
        }
    private val loops =
        object : VideoLoops {
            var loop: VideoLoop? = VideoLoop("/loops/a.mp4", "video", 60_000, listOf(90_000))
            val forgotten = mutableListOf<String>()

            override suspend fun saved(songId: String, choice: SongChoice) = loop?.takeIf { it.videoId !in choice.rejected }

            override suspend fun find(song: LoopSong, choice: SongChoice, onlyPicked: Boolean) = saved(song.id, choice)

            override suspend fun videos(song: LoopSong, rejected: Set<String>) = emptyList<VideoHit>()

            override suspend fun mostReplayedMs(videoId: String, durationMs: Long): Long? = 70_000

            override suspend fun forget(songId: String, videoId: String) {
                forgotten += videoId
            }

            override suspend fun size() = 0L

            override suspend fun trim(maxBytes: Long, keep: String?) = Unit
        }
    private val settings = CanvasSettings(store)
    private val chorus = Chorus(repository)
    private val canvas = SongCanvas(settings, store, repository, fake<CacheRepository> { _, _ -> Unit }, chorus, loops)

    private fun song(
        canvasUrl: String? = null,
        id: String = "song",
    ) = SongEntity(
        videoId = id,
        duration = "3:20",
        durationSeconds = 200,
        isAvailable = true,
        isExplicit = false,
        likeStatus = "INDIFFERENT",
        title = "Title",
        videoType = "",
        category = null,
        resultType = null,
        canvasUrl = canvasUrl,
    )

    @BeforeTest
    fun theWindowIsSeen() {
        AppOnScreen.set(true)
        FailedClips.clear()
    }

    @Test
    fun theUsersOwnMusicIsNotLookedUp() =
        runBlocking {
            assertNull(canvas.find(song(id = "own:song:nas:1"), 200))
            loops.loop = null
            assertNull(canvas.find(song(id = "own:song:nas:1"), 200))
            assertEquals(0, asked)
        }

    @Test
    fun aClipThatWouldNotPlayGivesWayToTheNextSource() =
        runBlocking {
            apple = Resource.Success(CanvasResult(true, "https://apple/a.m3u8", null))
            FailedClips.report("/loops/a.mp4")
            assertEquals("https://apple/a.m3u8", canvas.find(song(), 200)?.canvasUrl)
            FailedClips.report("https://apple/a.m3u8")
            assertNull(canvas.find(song(), 200))
            assertNull(canvas.shown.value)
            // Not remembered as a song without one.
            FailedClips.clear()
            assertEquals("/loops/a.mp4", canvas.find(song(), 200)?.canvasUrl)
        }

    @Test
    fun aSavedPictureIsCheckedLikeAFreshOne() =
        runBlocking {
            loops.loop = null
            spotifyCanvas = true
            spotify = Resource.Error("no connection")
            assertEquals("https://canvaz.scdn.co/a.mp4", canvas.find(song("https://canvaz.scdn.co/a.mp4"), 200)?.canvasUrl)
            assertNull(canvas.find(song("https://elsewhere.example/a.mp4"), 200))
            FailedClips.report("https://canvaz.scdn.co/a.mp4")
            assertNull(canvas.find(song("https://canvaz.scdn.co/a.mp4"), 200))
        }

    @Test
    fun whatShowsStaysUnlessASourceBeforeItHasSomething() =
        runBlocking {
            apple = Resource.Success(CanvasResult(true, "https://apple/a.m3u8", null))
            settings.setOrder(listOf(CanvasSource.APPLE, CanvasSource.MUSIC_VIDEO))
            val first = canvas.find(song(), 200)
            assertEquals(first, canvas.find(song(), 200, keepShown = true))
            assertEquals(1, asked)
            settings.setOrder(listOf(CanvasSource.MUSIC_VIDEO, CanvasSource.APPLE))
            assertEquals("/loops/a.mp4", canvas.find(song(), 200, keepShown = true)?.canvasUrl)
        }

    @Test
    fun theChorusIsFoundInWordByWordLyrics() =
        runBlocking {
            fun line(
                second: Int,
                words: String,
            ) = Line(
                endTimeMs = "0",
                startTimeMs = "${second * 1000}",
                syllables = emptyList(),
                words = words.split(' ').withIndex().joinToString(" ") { (i, word) -> "<00:${second + i}.00>$word" },
            )
            lyrics =
                LyricsEntity(
                    videoId = "song",
                    error = false,
                    lines = listOf(line(10, "one line"), line(20, "la la chorus"), line(30, "another line"), line(40, "la la chorus")),
                    syncType = "RICH_SYNCED",
                )
            assertEquals(20_000, chorus.startMs("song", 200_000))
        }

    @Test
    fun theFirstSourceWithAPictureIsShown() =
        runBlocking {
            apple = Resource.Success(CanvasResult(true, "https://apple/a.m3u8", "https://apple/still.jpg"))
            assertEquals("/loops/a.mp4", canvas.find(song(), 200)?.canvasUrl)
            assertEquals(CanvasSource.MUSIC_VIDEO, canvas.shown.value?.source)
            canvas.change("song") { it.switched(CanvasSource.MUSIC_VIDEO, false) }
            assertEquals("https://apple/a.m3u8", canvas.find(song(), 200)?.canvasUrl)
        }

    @Test
    fun aVideoTurnedAwayIsNotShownAgain() =
        runBlocking {
            canvas.find(song(), 200)
            canvas.reject(canvas.shown.value!!)
            assertEquals(listOf("video"), loops.forgotten)
            assertNull(canvas.find(song(), 200))
        }

    @Test
    fun aSourceWithNothingIsNotAskedAgainAndOneThatFailedIs() =
        runBlocking {
            loops.loop = null
            repeat(2) { assertNull(canvas.find(song(), 200)) }
            assertEquals(1, asked)
            canvas.change("song") { it }
            apple = Resource.Error("no connection")
            repeat(2) { assertEquals("https://apple/old.m3u8", canvas.find(song("https://apple/old.m3u8"), 200)?.canvasUrl) }
            assertEquals(3, asked)
        }

    @Test
    fun theListenersOwnPartGoesFirst() =
        runBlocking {
            val parts = BestParts(settings, chorus, loops)
            parts.follow("song", 200_000) { 4_000 }
            assertEquals(SongPart("song", 70_000, own = false, knownAtMs = 4_000), parts.part.value)
            parts.setOwn("song", 30_000)
            parts.follow("song", 200_000) { 4_000 }
            assertEquals(SongPart("song", 30_000, own = true, knownAtMs = 4_000, hasOther = true), parts.part.value)
            // The switch is only the button's.
            settings.setBestPart(false)
            parts.follow("song", 200_000) { 4_000 }
            assertEquals(30_000, parts.part.value?.startMs)
            parts.setOwn("the song before", 10_000)
            assertEquals("song", parts.part.value?.songId)
        }

    @Test
    fun theButtonShowsEarlyInTheSongAndSoonAfterThePartIsFound() {
        assertEquals(30_000, BestPart.buttonUntilMs(60_000, 0))
        assertEquals(35_000, BestPart.buttonUntilMs(60_000, 20_000))
        assertEquals(45_000, BestPart.buttonUntilMs(60_000, 200_000))
        assertEquals(7_000, BestPart.buttonUntilMs(10_000, 0))
    }
}
