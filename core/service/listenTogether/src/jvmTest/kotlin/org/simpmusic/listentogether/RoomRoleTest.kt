/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.listentogether

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.protobuf.ProtoBuf
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Who leads the room and what it plays, after a drop and when the host changes. Never opens a connection. */
class RoomRoleTest {
    private val codec = MessageCodec()
    private val session = ListenTogetherSession(ListenTogetherClient(clientVersion = "test", userAgent = "test"))
    private val state get() = session.state.value

    private val songA = TrackInfo(id = "a", title = "A")
    private val songB = TrackInfo(id = "b", title = "B")
    private val songC = TrackInfo(id = "c", title = "C")

    @AfterTest
    fun close() = session.release()

    @Test
    fun `a guest back after a drop gets everything the room did meanwhile`() {
        join()
        val before = state.entry
        reconnect(isHost = false)
        assertEquals(songB, state.currentTrack)
        assertTrue(state.isPlaying)
        assertEquals(30_000L to 777L, state.position to state.lastActionServerTime)
        assertEquals(listOf(songC), state.queue)
        assertEquals(listOf("me", "other"), state.members.map { it.userId })
        assertEquals("other", state.members.single { it.isHost }.userId)
        assertFalse(state.isHost)
        assertTrue(state.entry > before)
    }

    @Test
    fun `the same state still counts as new after a drop`() {
        join()
        reconnect(isHost = false)
        val before = state
        reconnect(isHost = false)
        assertEquals(before.copy(entry = state.entry), state)
        assertTrue(state.entry > before.entry)
    }

    @Test
    fun `a host who lost the room to another one follows it`() {
        create()
        receive(MessageTypes.JOIN_REQUEST, JoinRequestPayload(userId = "x", username = "X"))
        reconnect(isHost = false)
        assertFalse(state.isHost || state.takingOver)
        assertEquals(songB, state.currentTrack)
        assertTrue(state.joinRequests.isEmpty())
    }

    @Test
    fun `a guest who comes back as host takes the room over first`() {
        join()
        reconnect(isHost = true)
        assertTrue(state.isHost && state.takingOver)
        session.finishTakeover(state.entry)
        assertFalse(state.takingOver)
    }

    @Test
    fun `a host who still is host keeps leading`() {
        create()
        reconnect(isHost = true)
        assertTrue(state.isHost)
        assertFalse(state.takingOver)
    }

    @Test
    fun `a drop during a takeover doesn't end it, and the first one can't end the second`() {
        join()
        hostIs("me")
        val first = state.entry
        reconnect(isHost = true)
        session.finishTakeover(first)
        assertTrue(state.takingOver)
    }

    @Test
    fun `without a state the room stays as it was`() {
        join()
        receive(MessageTypes.RECONNECTED, ReconnectedPayload(roomCode = "ROOM", userId = "me"))
        assertEquals(songA, state.currentTrack)
        assertEquals(listOf("me", "other"), state.members.map { it.userId })
        assertFalse(state.isHost)
    }

    @Test
    fun `an answer without any content doesn't take the lead away`() {
        create()
        receive(MessageTypes.RECONNECTED, ReconnectedPayload())
        assertTrue(state.isHost)
        assertEquals("ROOM", state.roomCode)
    }

    @Test
    fun `a room left during the drop stays left`() =
        runBlocking {
            join()
            session.leaveRoom().join()
            reconnect(isHost = false)
            assertNull(state.roomCode)
        }

    @Test
    fun `made host and guest again are both new entries`() {
        join()
        val guest = state.entry
        hostIs("me")
        assertTrue(state.isHost && state.takingOver)
        val host = state.entry
        assertTrue(host > guest)
        // The server repeating itself is not a second takeover.
        session.finishTakeover(host)
        hostIs("me")
        assertEquals(host, state.entry)
        assertFalse(state.takingOver)
        hostIs("other")
        assertFalse(state.isHost || state.takingOver)
        assertTrue(state.entry > host)
        assertEquals("other", state.members.single { it.isHost }.userId)
    }

    @Test
    fun `a host remembers what they played for when they hand the room over`() =
        runBlocking {
            join()
            hostIs("me")
            session.sendPlaybackAction(PlaybackActions.CHANGE_TRACK, "b", 0L, songB).join()
            session.sendPlaybackAction(PlaybackActions.PLAY, "", 1_000L, null).join()
            hostIs("other")
            assertEquals(songB, state.currentTrack)
            assertTrue(state.isPlaying)
            assertEquals(1_000L, state.position)
        }

    @Test
    fun `a new queue leaves the position and its time together`() {
        join()
        receive(MessageTypes.SYNC_PLAYBACK, PlaybackActionPayload(PlaybackActions.PLAY, position = 5_000L, capturedAtServerTime = 100L))
        receive(
            MessageTypes.SYNC_PLAYBACK,
            PlaybackActionPayload(PlaybackActions.SYNC_QUEUE, queue = listOf(songC), capturedAtServerTime = 90_000L),
        )
        assertEquals(5_000L to 100L, state.position to state.lastActionServerTime)
        assertEquals(listOf(songC), state.queue)
    }

    @Test
    fun `a synced position comes with its own time`() {
        join()
        receive(MessageTypes.SYNC_STATE, SyncStatePayload(currentTrack = songA, isPlaying = true, position = 60_000L, lastUpdate = 500L))
        assertEquals(60_000L to 500L, state.position to state.lastActionServerTime)
    }

    @Test
    fun `the clock places a guest anew, never a host`() {
        join()
        val guest = state.entry
        session.onEvent(ListenTogetherEvent.ClockReady)
        assertTrue(state.entry > guest)
        hostIs("me")
        val host = state.entry
        session.onEvent(ListenTogetherEvent.ClockReady)
        assertEquals(host, state.entry)
    }

    private fun create() = receive(MessageTypes.ROOM_CREATED, RoomCreatedPayload(roomCode = "ROOM", userId = "me"))

    private fun join() =
        receive(
            MessageTypes.JOIN_APPROVED,
            JoinApprovedPayload(roomCode = "ROOM", userId = "me", state = RoomState(users = users(host = "other"), currentTrack = songA)),
        )

    private fun hostIs(userId: String) = receive(MessageTypes.HOST_CHANGED, HostChangedPayload(newHostId = userId))

    private fun reconnect(isHost: Boolean) =
        receive(
            MessageTypes.RECONNECTED,
            ReconnectedPayload(
                roomCode = "ROOM",
                userId = "me",
                state =
                    RoomState(
                        roomCode = "ROOM",
                        users = users(host = if (isHost) "me" else "other"),
                        currentTrack = songB,
                        isPlaying = true,
                        position = 30_000L,
                        lastUpdate = 777L,
                        queue = listOf(songC),
                    ),
                isHost = isHost,
            ),
        )

    private fun users(host: String) = listOf("me", "other").map { UserInfo(userId = it, username = it, isHost = it == host, isConnected = true) }

    private fun receive(
        type: String,
        payload: Any,
    ) = session.onEvent(ListenTogetherEvent.Message(type, wire(type, payload)))

    /** RECONNECTED goes over the wire format; the codec never encodes the server's other messages. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun wire(
        type: String,
        payload: Any,
    ): Any? =
        if (payload is ReconnectedPayload) {
            val proto = ProtoBuf { encodeDefaults = false }
            codec.decodePayload(type, proto.encodeToByteArray(ReconnectedPayload.serializer(), payload))
        } else {
            payload
        }
}
