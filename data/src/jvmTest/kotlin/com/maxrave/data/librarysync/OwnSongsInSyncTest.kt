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

package com.maxrave.data.librarysync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.maxrave.data.db.Converters
import com.maxrave.data.db.MusicDatabase
import com.maxrave.data.db.datasource.LocalDataSource
import com.maxrave.domain.data.entities.LocalPlaylistEntity
import com.maxrave.domain.data.entities.PairSongLocalPlaylist
import com.maxrave.domain.data.entities.SongEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the other device sends about a playlist, applied to a real database where it also holds the user's own songs. */
class OwnSongsInSyncTest {
    @Test
    fun `a new order leaves each own song behind the song it follows`() =
        withDatabase { database, applier ->
            val id = database.playlist(listOf(OWN_1, "a", OWN_2, OWN_3, "b", "c"))
            assertTrue(applier.apply(order("b", "c", "a")))
            assertEquals(listOf(OWN_1, "b", "c", "a", OWN_2, OWN_3), database.getSyncDao().playlistOrder(id))
        }

    @Test
    fun `an order that changes nothing moves no own song`() =
        withDatabase { database, applier ->
            val songs = listOf("a", OWN_1, "b", OWN_2)
            val id = database.playlist(songs)
            assertTrue(applier.apply(order("a", "b")))
            assertEquals(songs, database.getSyncDao().playlistOrder(id))
        }

    @Test
    fun `without own songs an order is taken as before`() {
        assertEquals(listOf("c", "a", "b"), keepOwnSongs(listOf("a", "b", "c"), listOf("c", "a", "b")))
    }

    @Test
    fun `a rename on the other device leaves an own cover here`() =
        withDatabase { database, applier ->
            val id = database.playlist(emptyList(), cover = OWN_COVER)
            assertTrue(applier.apply(meta(PlaylistMeta("renamed"))))
            val playlist = database.getSyncDao().localPlaylist(id)!!
            assertEquals("renamed" to OWN_COVER, playlist.title to playlist.thumbnail)
        }

    @Test
    fun `an own cover on the other device leaves the cover here`() =
        withDatabase { database, applier ->
            val id = database.playlist(emptyList(), cover = "https://a/1.jpg")
            assertTrue(applier.apply(meta(PlaylistMeta(NAME, ownCover = true))))
            assertEquals("https://a/1.jpg", database.getSyncDao().localPlaylist(id)!!.thumbnail)
        }

    @Test
    fun `a cover removed or changed on the other device still syncs`() =
        withDatabase { database, applier ->
            val id = database.playlist(emptyList(), cover = "https://a/1.jpg")
            applier.apply(meta(PlaylistMeta(NAME, thumbnail = "https://a/2.jpg")))
            assertEquals("https://a/2.jpg", database.getSyncDao().localPlaylist(id)!!.thumbnail)
            applier.apply(meta(PlaylistMeta(NAME)))
            assertEquals(null, database.getSyncDao().localPlaylist(id)!!.thumbnail)
        }

    @Test
    fun `an unchanged SimpMusic sees nothing new unless the cover is an own one`() {
        assertFalse("ownCover" in syncJson.encodeToString(PlaylistMeta.serializer(), PlaylistMeta("a", "https://a/1.jpg")))
        assertTrue("ownCover" in syncJson.encodeToString(PlaylistMeta.serializer(), PlaylistMeta("a", ownCover = true)))
        assertFalse(syncJson.decodeFromString(PlaylistMeta.serializer(), """{"title":"a","unknown":1}""").ownCover)
    }

    @Test
    fun `at pairing the same playlist is known although it also holds own songs here`() =
        withDatabase { database, applier ->
            val id = database.playlist(listOf("a", OWN_1, "b"), syncId = "here")
            val theirs = PlaylistMeta(NAME, songs = songSetKey(listOf("a", "b")))
            assertTrue(applier.apply(meta(theirs)))
            assertEquals(listOf(id to SYNC_ID), database.getSyncDao().localPlaylists().map { it.id to it.syncId })
        }

    private fun order(vararg songs: String) =
        change(SyncKind.LOCAL_PLAYLIST_ORDER, SyncOp.SET, syncJson.encodeToString(ListSerializer(String.serializer()), songs.toList()))

    private fun meta(meta: PlaylistMeta) =
        change(SyncKind.LOCAL_PLAYLIST, SyncOp.UPSERT, syncJson.encodeToString(PlaylistMeta.serializer(), meta))

    private fun change(
        kind: String,
        op: String,
        value: String,
    ) = ChangeWire(id = "change", entity = kind, key = SYNC_ID, op = op, value = value, at = 1, device = "other")

    private suspend fun SyncApplier.apply(change: ChangeWire): Boolean =
        withContext(SyncApplying) { applyOne(change, emptyMap(), "this", mutableSetOf()) { true } }

    private suspend fun MusicDatabase.playlist(
        songs: List<String>,
        cover: String? = null,
        syncId: String = SYNC_ID,
    ): Long {
        val dao = getDatabaseDao()
        val id = dao.insertLocalPlaylist(LocalPlaylistEntity(title = NAME, thumbnail = cover, syncId = syncId))
        songs.forEachIndexed { index, videoId ->
            dao.insertSong(song(videoId))
            dao.insertPairSongLocalPlaylist(PairSongLocalPlaylist(playlistId = id, songId = videoId, position = index))
        }
        return id
    }

    private fun song(videoId: String) =
        SongEntity(
            videoId = videoId,
            duration = "3:00",
            durationSeconds = 180,
            isAvailable = true,
            isExplicit = false,
            likeStatus = "",
            title = videoId,
            videoType = "",
            category = null,
            resultType = null,
        )

    private fun withDatabase(test: suspend (MusicDatabase, SyncApplier) -> Unit) {
        val folder = File.createTempFile("sync", "").apply { delete(); mkdirs() }
        val database =
            Room
                .databaseBuilder<MusicDatabase>(File(folder, "music.db").absolutePath)
                .addTypeConverter(Converters())
                .setDriver(BundledSQLiteDriver())
                .build()
        try {
            val recorder = SyncChangeRecorder(database.getSyncDao(), SyncPrefs(NothingStored))
            val applier = SyncApplier(database.getSyncDao(), LocalDataSource(database.getDatabaseDao(), database, recorder))
            runBlocking { test(database, applier) }
        } finally {
            database.close()
            folder.deleteRecursively()
        }
    }

    private object NothingStored : DataStore<Preferences> {
        override val data: Flow<Preferences> = emptyFlow()

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = error("not used")
    }

    private companion object {
        const val SYNC_ID = "playlist"
        const val NAME = "Mixed"
        const val OWN_1 = "own:song:navidrome-1:1"
        const val OWN_2 = "own:song:navidrome-1:2"
        const val OWN_3 = "own:song:navidrome-1:3"
        const val OWN_COVER = "own:cover:navidrome-1:9"
    }
}
