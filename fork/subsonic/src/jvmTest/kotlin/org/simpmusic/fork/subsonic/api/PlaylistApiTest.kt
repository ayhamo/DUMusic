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
package org.simpmusic.fork.subsonic.api

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.subsonic.SubsonicServerTest
import org.simpmusic.fork.subsonic.error.SubsonicException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaylistApiTest : SubsonicServerTest() {
    @Test
    fun playlists() {
        val playlists = asked("getPlaylists", answer = "playlists") { playlists.playlists() }
        assertEquals(listOf("Evening" to false, "Most played" to true), playlists.map { it.name to it.readonly })
        assertEquals(" two  spaces ", playlists.first().comment, "a comment is kept exactly")
    }

    @Test
    fun playlist() {
        val playlist = asked("getPlaylist", "id" to "p1", answer = "playlist") { playlists.playlist("p1") }
        assertEquals(listOf("s1", "s2"), playlist.songs.map { it.id })
        assertEquals("ayla", playlist.owner)
    }

    @Test
    fun create() {
        val id = asked("createPlaylist", "name" to "Evening", "songId" to "s1", "songId" to "s2", answer = "playlist") {
            playlists.create("Evening", listOf("s1", "s2"))
        }
        assertEquals("p1", id)
    }

    @Test
    fun `an older server doesn't name the new playlist, so it is looked up`() {
        server.answer("ok")
        server.answer("playlists")
        assertEquals("p1", runBlocking { client.playlists.create("Evening") })
    }

    @Test
    fun delete() = asked("deletePlaylist", "id" to "p1") { playlists.delete("p1") }

    @Test
    fun edit() = asked("updatePlaylist", "playlistId" to "p1", "name" to "Night", "public" to "false") {
        playlists.edit("p1", name = "Night", public = false)
    }

    @Test
    fun remove() = asked("updatePlaylist", "playlistId" to "p1", "songIndexToRemove" to "0", "songIndexToRemove" to "4") {
        playlists.remove("p1", listOf(0, 4))
    }

    @Test
    fun `songs are added 200 at a time, in order`() = runBlocking {
        val ids = (1..450).map { "song-$it" }
        repeat(3) { server.answer("ok") }
        client.playlists.add("p1", ids)
        assertEquals(listOf(200, 200, 50), server.requests.map { it.params.getAll("songIdToAdd")?.size })
        assertEquals(ids, server.requests.flatMap { it.params.getAll("songIdToAdd").orEmpty() })
    }

    @Test
    fun reorder() = runBlocking {
        server.answer("playlist")
        server.answer("playlist")
        client.playlists.reorder("p1", listOf("s2", "s1"))
        val change = server.requests.last()
        assertEquals("createPlaylist", change.endpoint)
        assertEquals(listOf("playlistId" to "p1", "songId" to "s2", "songId" to "s1"), change.ownParams())
    }

    @Test
    fun `a playlist changed elsewhere isn't overwritten`() {
        server.answer("playlist")
        failure<SubsonicException.PlaylistChanged> { client.playlists.reorder("p1", listOf("s3", "s2", "s1")) }
        assertEquals(listOf("getPlaylist"), server.requests.map { it.endpoint })
    }

    @Test
    fun `a long comment goes in the body, login and all`() = runBlocking {
        val comment = "x".repeat(20_000)
        server.answer("ok")
        client.playlists.edit("p1", comment = comment)
        val request = server.requests.single()
        assertEquals("POST" to "", request.method to request.query)
        assertEquals(comment, request.params["comment"])
        assertTrue("u" in request.params)
    }

    @Test
    fun `someone else's playlist`() {
        server.fail(50, "User is not authorized for the given operation")
        failure<SubsonicException.NotAllowed> { client.playlists.delete("p2") }
    }
}
