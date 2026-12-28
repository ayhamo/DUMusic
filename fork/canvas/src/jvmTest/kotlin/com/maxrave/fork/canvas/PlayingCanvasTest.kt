/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.canvas.CanvasResult
import com.maxrave.domain.data.player.AppOnScreen
import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.data.player.GenericMediaMetadata
import com.maxrave.domain.fork.FailedClips
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.NowPlayingTrackState
import com.maxrave.domain.repository.CacheRepository
import com.maxrave.domain.repository.LyricsCanvasRepository
import com.maxrave.domain.utils.Resource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The lookups of the playing song: which songs have them, and what has the song looked up again. */
class PlayingCanvasTest {
    private val stored = MutableStateFlow(emptyMap<String, String>())
    private val apple = MutableStateFlow("TRUE")
    private val nowPlaying = MutableStateFlow(NowPlayingTrackState.initial())
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    /** Every answer the player was given. */
    private val shown = mutableListOf<String?>()

    private inline fun <reified T> fake(crossinline answer: (name: String, args: List<Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf<Class<*>>(T::class.java)) { _, method, args ->
            answer(method.name, args.orEmpty().toList())
        } as T

    private val store =
        fake<DataStoreManager> { name, args ->
            when (name) {
                "getString" -> stored.map { it[args[0]] }
                "putString" -> stored.update { it + (args[0] as String to args[1] as String) }
                "getAmAnimatedArtwork" -> apple
                "getSpotifyCanvas" -> flowOf("FALSE")
                "getSpdc" -> flowOf("")
                else -> error(name)
            }
        }
    private val repository =
        fake<LyricsCanvasRepository> { name, _ ->
            when (name) {
                "getAMAnimatedArtwork" -> flowOf(Resource.Success(CanvasResult(true, "https://apple/a.m3u8", null)))
                "getSavedLyrics" -> flowOf(null)
                else -> Unit
            }
        }
    private val player =
        fake<MediaPlayerHandler> { name, _ ->
            when (name) {
                "getNowPlayingState" -> nowPlaying
                "getProgress", "getPlayerDuration" -> 0L
                else -> error(name)
            }
        }
    private val loops =
        object : VideoLoops {
            override suspend fun saved(songId: String, choice: SongChoice) = VideoLoop("/loops/a.mp4", "video", 60_000, emptyList())

            override suspend fun find(song: LoopSong, choice: SongChoice, onlyPicked: Boolean) = saved(song.id, choice)

            override suspend fun videos(song: LoopSong, rejected: Set<String>) = emptyList<VideoHit>()

            override suspend fun mostReplayedMs(videoId: String, durationMs: Long): Long? = 70_000

            override suspend fun forget(songId: String, videoId: String) = Unit

            override suspend fun size() = 0L

            override suspend fun trim(maxBytes: Long, keep: String?) = Unit
        }
    private val tools = CanvasTools(store, repository, fake<CacheRepository> { _, _ -> Unit }, player, loops) { false }

    private fun play(
        id: String = "song",
        type: String = MERGING_DATA_TYPE.SONG,
    ) {
        val song =
            SongEntity(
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
            )
        nowPlaying.value = NowPlayingTrackState(GenericMediaItem(id, id, GenericMediaMetadata(description = type)), null, song)
        tools.playing.attach(scope) { _, picture -> shown += picture?.canvasUrl }
        tools.playing.findCanvas(200)
        tools.playing.findBestPart()
    }

    @BeforeTest
    fun start() {
        AppOnScreen.set(true)
        FailedClips.clear()
    }

    @AfterTest
    fun end() {
        scope.cancel()
        FailedClips.clear()
    }

    @Test
    fun anotherOrderCountsAtOnceAndLeavesTheRightCanvasAlone() =
        runBlocking {
            play()
            tools.settings.setOrder(listOf(CanvasSource.APPLE, CanvasSource.MUSIC_VIDEO))
            assertEquals(listOf<String?>("/loops/a.mp4", "https://apple/a.m3u8"), shown)
            // Apple is still the first that is on: the same picture, and never none in between.
            tools.settings.setMusicVideo(false)
            assertEquals(setOf<String?>("https://apple/a.m3u8"), shown.drop(1).toSet())
        }

    @Test
    fun aSourceTurnedOffGoesAtOnce() =
        runBlocking {
            play()
            tools.settings.setMusicVideo(false)
            assertEquals(listOf("/loops/a.mp4", null, "https://apple/a.m3u8"), shown)
        }

    @Test
    fun aClipThatWouldNotPlayIsReplacedAndNotTriedAgain() {
        play()
        FailedClips.report("https://apple/another.m3u8")
        assertEquals(1, shown.size)
        FailedClips.report("/loops/a.mp4")
        FailedClips.report("/loops/a.mp4")
        FailedClips.report("https://apple/a.m3u8")
        assertEquals(listOf("/loops/a.mp4", null, "https://apple/a.m3u8", null, null), shown)
    }

    @Test
    fun onlySongsOfYouTubesAreAsked() {
        play(type = MERGING_DATA_TYPE.VIDEO)
        play(id = "own:song:nas:1")
        assertEquals(emptyList(), shown)
        assertNull(tools.bestParts.part.value)
        play()
        assertEquals(70_000, tools.bestParts.part.value?.startMs)
    }
}
