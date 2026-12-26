/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.data.listentogether.ListenTogetherPlaybackBridge
import com.maxrave.domain.data.model.listentogether.ListenTogetherRoom
import com.maxrave.domain.data.model.listentogether.RoomMember
import com.maxrave.domain.data.model.listentogether.RoomTrack
import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.data.player.PlayerConstants
import com.maxrave.domain.mediaservice.handler.ControlState
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.mediaservice.handler.RepeatState
import com.maxrave.domain.mediaservice.handler.SimpleMediaState
import com.maxrave.domain.mediaservice.player.MediaPlayerInterface
import com.maxrave.domain.repository.ListenTogetherRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.simpmusic.listentogether.PlaybackActions
import org.simpmusic.listentogether.RoomCommands
import org.simpmusic.listentogether.TrackInfo
import java.lang.reflect.Proxy
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The real bridge between a fake player and a fake room: what a new host plays and what the room hears of it. */
class HostTakeoverTest {
    private val songA = RoomTrack(id = "a", title = "A", artist = "Artist")
    private val songB = RoomTrack(id = "b", title = "B", artist = "Artist")

    private val room = MutableStateFlow(ListenTogetherRoom())
    private val player = FakePlayer()
    private val sent = mutableListOf<String>()
    private var clockKnown = true
    private var commandTimed = true

    @Test
    fun `the room's song comes first and isn't sent as a new one`() =
        inRoom {
            player.starts("old")
            promote(currentTrack = songA, queue = listOf(songB), isPlaying = true, position = 60_000L)
            settle()
            assertEquals("a", player.nowPlaying.value?.mediaId)
            assertEquals(60_000L + ON_THE_WAY, player.position)
            assertTrue(player.playWhenReady)
            assertEquals(listOf("a", "b"), player.queueIds())
            assertFalse(sent.any { it.startsWith("change_track") })
            assertFalse(room.value.takingOver)

            sent.clear()
            player.starts("b")
            settle()
            assertEquals("change_track b", sent.first())
        }

    @Test
    fun `a paused room stays paused`() =
        inRoom {
            player.starts("old")
            promote(currentTrack = songA, isPlaying = false, position = 60_000L)
            settle()
            assertEquals("a", player.nowPlaying.value?.mediaId)
            assertEquals(60_000L, player.position)
            assertFalse(player.playWhenReady)
            // This player's own pause may be repeated to the room, which is paused already.
            assertEquals(emptyList(), sent - "pause ")
        }

    @Test
    fun `a song that is already here isn't loaded again`() =
        inRoom {
            player.starts("a")
            promote(currentTrack = songA, isPlaying = true, position = 60_000L)
            settle()
            assertEquals(0, player.loads)
            assertEquals(60_000L + ON_THE_WAY, player.position)
            assertFalse(room.value.takingOver)
        }

    @Test
    fun `without the server's clock the room isn't set back`() =
        inRoom {
            clockKnown = false
            player.starts("a")
            player.position = 90_000L
            // The last command, long ago: the room itself is near this player by now.
            promote(currentTrack = songA, isPlaying = true, position = 10_000L)
            settle()
            assertEquals(90_000L, player.position)
            assertEquals(emptyList(), sent)
            assertFalse(room.value.takingOver)
        }

    @Test
    fun `a last command without a time doesn't set the room back`() =
        inRoom {
            commandTimed = false
            player.starts("a")
            player.position = 90_000L
            promote(currentTrack = songA, isPlaying = true, position = 10_000L)
            settle()
            assertEquals(90_000L, player.position)
            assertEquals(emptyList(), sent)
            assertFalse(room.value.takingOver)
        }

    @Test
    fun `a song that can't load blocks only until the host plays another`() =
        inRoom {
            player.starts("old")
            player.broken += "a"
            promote(currentTrack = songA, isPlaying = true)
            settle()
            assertEquals(emptyList(), sent)
            assertTrue(room.value.takingOver)

            player.starts("b")
            settle()
            assertEquals("change_track b", sent.first())
            assertFalse(room.value.takingOver)
        }

    @Test
    fun `a player that refuses the song doesn't end the bridge`() =
        inRoom {
            player.starts("old")
            player.refuses = true
            promote(currentTrack = songA, isPlaying = true)
            settle()
            assertEquals(emptyList(), sent)

            player.refuses = false
            player.starts("b")
            settle()
            assertEquals("change_track b", sent.first())
        }

    @Test
    fun `a room without a song waits for the host to start one`() =
        inRoom {
            player.starts("old")
            promote(currentTrack = null)
            settle()
            assertEquals(emptyList(), sent)

            player.setPlaying(false)
            settle()
            player.setPlaying(true)
            settle()
            assertEquals("change_track old", sent.first())
            assertFalse(room.value.takingOver)
        }

    @Test
    fun `a host replaced while loading publishes nothing and follows`() =
        inRoom {
            player.starts("old")
            player.broken += "a"
            promote(currentTrack = songA, isPlaying = true)
            delay(50)
            room.update { it.copy(isHost = false, takingOver = false, entry = it.entry + 1, currentTrack = songB) }
            settle()
            assertEquals("b", player.nowPlaying.value?.mediaId)
            assertEquals(emptyList(), sent)
        }

    @Test
    fun `somebody new in the room during a takeover hears nothing of the old song`() =
        inRoom {
            player.starts("old")
            player.broken += "a"
            promote(currentTrack = songA, isPlaying = true)
            delay(50)
            room.update { it.copy(members = listOf(member("me"), member("x"))) }
            settle()
            assertEquals(emptyList(), sent)
        }

    @Test
    fun `who opens a room shares what already plays`() =
        inRoom {
            player.starts("old")
            settle()
            room.value = ListenTogetherRoom(roomCode = "ROOM", isHost = true, entry = 2)
            settle()
            assertEquals(listOf("change_track old", "play "), sent)
        }

    @Test
    fun `a host back after a drop tells the room what it missed`() =
        inRoom {
            player.starts("a")
            settle()
            room.value = ListenTogetherRoom(roomCode = "ROOM", isHost = true, entry = 2, currentTrack = songA)
            settle()
            // Still the same song: it isn't started over for everybody.
            assertEquals(listOf("play "), sent)

            sent.clear()
            player.starts("b")
            room.update { it.copy(entry = 3) }
            settle()
            assertTrue("change_track b" in sent)
        }

    @Test
    fun `a guest back after a drop gets the song they missed, paused if the room is`() =
        inRoom {
            follow(currentTrack = songA, isPlaying = true)
            settle()
            assertTrue(player.playWhenReady)

            follow(currentTrack = songB, isPlaying = false, position = 5_000L)
            settle()
            assertEquals("b", player.nowPlaying.value?.mediaId)
            assertEquals(5_000L, player.position)
            assertFalse(player.playWhenReady)
            assertEquals(emptyList(), sent)
        }

    @Test
    fun `a host who is a guest now drops their own song, even for one they followed before`() =
        inRoom {
            follow(currentTrack = songA, isPlaying = true)
            settle()
            promote(currentTrack = songA, isPlaying = true)
            settle()
            player.starts("b")
            settle()
            follow(currentTrack = songA, isPlaying = true, position = 8_000L)
            settle()
            assertEquals("a", player.nowPlaying.value?.mediaId)
            assertEquals(8_000L + ON_THE_WAY, player.position)
        }

    @Test
    fun `a guest who paused stays paused after a drop`() =
        inRoom {
            follow(currentTrack = songA, isPlaying = true)
            settle()
            player.setPlaying(false)
            settle()
            follow(currentTrack = songA, isPlaying = true, position = 30_000L)
            settle()
            assertFalse(player.playWhenReady)
        }

    @Test
    fun `a host's own song never reaches the room, which waits`() =
        inRoom {
            player.starts("own:song:device:C%3A%2Fme.flac")
            room.value = ListenTogetherRoom(roomCode = "ROOM", isHost = true, entry = 2)
            settle()
            assertEquals(setOf("pause "), sent.toSet())

            sent.clear()
            player.starts("b")
            settle()
            assertEquals("change_track b", sent.first())
            assertTrue("play " in sent)

            sent.clear()
            player.starts("own:song:device:C%3A%2Fme.flac")
            settle()
            assertEquals(setOf("pause "), sent.toSet())
        }

    @Test
    fun `only a guest leaves skipping to the host`() =
        inRoom {
            assertTrue(RoomGuest.follows)
            promote(currentTrack = null)
            settle()
            assertFalse(RoomGuest.follows)
        }

    private fun inRoom(test: suspend CoroutineScope.() -> Unit) =
        runTest {
            // The bridge's collectors never end by themselves; the background scope ends them with the test.
            ListenTogetherPlaybackBridge(repository(), commands, player.handler, backgroundScope, EmptyCoroutineContext, LOAD_TIMEOUT_MS).start()
            settle()
            follow(currentTrack = null)
            settle()
            test()
        }

    /** Virtual time: longer than the load timeout and the bridge's polls together. */
    private suspend fun settle() = delay(500)

    private fun follow(
        currentTrack: RoomTrack?,
        isPlaying: Boolean = false,
        position: Long = 0L,
    ) = enter(isHost = false, currentTrack, emptyList(), isPlaying, position)

    private fun promote(
        currentTrack: RoomTrack?,
        queue: List<RoomTrack> = emptyList(),
        isPlaying: Boolean = false,
        position: Long = 0L,
    ) = enter(isHost = true, currentTrack, queue, isPlaying, position)

    private fun enter(
        isHost: Boolean,
        currentTrack: RoomTrack?,
        queue: List<RoomTrack>,
        isPlaying: Boolean,
        position: Long,
    ) = room.update {
        it.copy(
            roomCode = "ROOM",
            isHost = isHost,
            takingOver = isHost,
            entry = it.entry + 1,
            currentTrack = currentTrack,
            queue = queue,
            isPlaying = isPlaying,
            position = position,
        )
    }

    private fun member(id: String) =
        RoomMember(userId = id, username = id, isHost = id == "me", isConnected = true)

    private fun repository() =
        fake<ListenTogetherRepository> { name, _ ->
            when (name) {
                "getRoom" -> room
                "requestSync" -> Unit
                else -> error("Unexpected call: $name")
            }
        }

    private val commands =
        object : RoomCommands {
            override val clockKnown get() = this@HostTakeoverTest.clockKnown
            override val positionKnown get() = clockKnown && commandTimed

            override fun positionAt(
                position: Long,
                isPlaying: Boolean,
            ) = if (isPlaying && positionKnown) position + ON_THE_WAY else position

            override fun sendPlaybackAction(
                action: String,
                trackId: String,
                position: Long,
                trackInfo: TrackInfo?,
                queue: List<TrackInfo>,
                queueTitle: String,
            ): Job {
                // A seek only repeats where this player is, which differs by the moment.
                if (action != PlaybackActions.SEEK) sent += "$action $trackId"
                return Job()
            }

            override fun sendQueue(
                tracks: List<TrackInfo>,
                queueTitle: String,
            ): Job = Job()

            override fun reportBufferReady(trackId: String): Job = Job()

            override fun finishTakeover(entry: Int) = room.update { if (it.entry == entry) it.copy(takingOver = false) else it }
        }

    private companion object {
        const val ON_THE_WAY = 2_000L
        const val LOAD_TIMEOUT_MS = 200L
    }
}

/** Plays at once whatever it is given, unless told that it can't. */
private class FakePlayer {
    val nowPlaying = MutableStateFlow<GenericMediaItem?>(null)
    val broken = mutableSetOf<String>()
    var refuses = false
    var loads = 0
    var position = 0L
    var playWhenReady = false

    private val queueData = MutableStateFlow<QueueData?>(QueueData())
    private val mediaState = MutableStateFlow<SimpleMediaState>(SimpleMediaState.Initial)
    private val control =
        MutableStateFlow(
            ControlState(
                isPlaying = false,
                isShuffle = false,
                repeatState = RepeatState.None,
                isLiked = false,
                isNextAvailable = false,
                isPreviousAvailable = false,
                isCrossfading = false,
                volume = 1f,
            ),
        )
    private var items = listOf<GenericMediaItem>()
    private var state = PlayerConstants.STATE_IDLE

    fun queueIds() =
        queueData.value
            ?.data
            ?.listTracks
            ?.map { it.videoId }

    /** The user, not the bridge, starts [id]. */
    fun starts(id: String) = load(GenericMediaItem.EMPTY.copy(mediaId = id), play = true)

    fun setPlaying(playing: Boolean) {
        playWhenReady = playing
        control.update { it.copy(isPlaying = playing && state == PlayerConstants.STATE_READY) }
    }

    private fun seek(to: Long) {
        position = to
    }

    private fun append(more: List<GenericMediaItem>) {
        items = items + more
    }

    private fun load(
        item: GenericMediaItem,
        play: Boolean,
    ) {
        items = listOf(item)
        position = 0L
        state = if (item.mediaId in broken) PlayerConstants.STATE_IDLE else PlayerConstants.STATE_READY
        nowPlaying.value = item
        setPlaying(play)
    }

    private val player =
        fake<MediaPlayerInterface> { name, args ->
            when (name) {
                "setCrossfadeSuppressed" -> Unit
                "getPlayWhenReady" -> playWhenReady
                "isPlaying" -> control.value.isPlaying
                "getPlaybackState" -> state
                "getCurrentPosition" -> position
                "getDuration" -> 180_000L
                "getBufferedPercentage" -> 100
                "getCurrentMediaItem" -> items.firstOrNull()
                "getCurrentMediaTimeLine" -> items
                "play" -> setPlaying(true)
                "pause" -> setPlaying(false)
                "seekTo" -> seek(args.single() as Long)
                else -> error("Unexpected call: $name")
            }
        }

    @Suppress("UNCHECKED_CAST")
    val handler =
        fake<MediaPlayerHandler> { name, args ->
            when (name) {
                "getPlayer" -> player
                "getNowPlaying" -> nowPlaying
                "getQueueData" -> queueData
                "getControlState" -> control
                "getSimpleMediaState" -> mediaState
                "setQueueData" -> queueData.update { QueueData(data = args.single() as QueueData.Data) }
                "clearMediaItems" -> if (refuses) error("The player is gone") else Unit
                "addMediaItem" -> {
                    loads++
                    load(args[0] as GenericMediaItem, play = args[1] as Boolean)
                }
                "addMediaItemList" -> append(args.single() as List<GenericMediaItem>)
                else -> error("Unexpected call: $name")
            }
        }
}

/** Fails on calls the tests don't model. */
private inline fun <reified T : Any> fake(crossinline answer: (name: String, args: Array<out Any?>) -> Any?): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
        answer(method.name, args ?: emptyArray<Any?>()).takeIf { method.returnType != Void.TYPE }
    } as T
