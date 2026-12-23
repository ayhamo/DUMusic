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
package org.simpmusic.fork.spotifyapp

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.maxrave.data.db.Converters
import com.maxrave.data.db.MusicDatabase
import com.maxrave.data.scrobble.Scrobbler
import com.maxrave.domain.data.entities.LocalPlaylistEntity
import com.maxrave.domain.data.entities.PairSongLocalPlaylist
import com.maxrave.domain.extension.now
import com.maxrave.domain.utils.toSongEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDateTime
import org.simpmusic.fork.spotify.JobScheduler
import org.simpmusic.fork.spotify.SpotifyJob
import org.simpmusic.fork.spotify.history.DownloadFile
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.match.YouTubeSearch
import org.simpmusic.fork.spotify.model.YouTubeArtist
import org.simpmusic.fork.spotify.model.YouTubeSong
import org.simpmusic.fork.spotifyapp.HistoryState.Outcome
import org.simpmusic.fork.spotifyapp.history.HistoryKeeper
import org.simpmusic.fork.spotifyapp.history.Statistics
import org.simpmusic.fork.spotifyapp.store.SavedMatches
import org.simpmusic.fork.spotifyapp.store.SavedPlays
import org.simpmusic.fork.spotifyapp.store.SpotifyDatabase
import org.simpmusic.fork.spotifyapp.youtube.toTrack
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Imports into SimpMusic's real database and looks at it through the queries the app itself uses. */
class HistoryKeeperTest {
    private val begin = LocalDateTime(2000, 1, 1, 0, 0)
    private val end = LocalDateTime(2100, 1, 1, 0, 0)

    private class App(own: SpotifyDatabase, folder: File) {
        val music = Room.databaseBuilder<MusicDatabase>(File(folder, "music.db").absolutePath)
            .addTypeConverter(Converters())
            .setDriver(BundledSQLiteDriver())
            .build()
        val dao = music.getDatabaseDao()
        val sync = music.getSyncDao()
        val catalogue = listOf(song("va", "Alpha"), song("vb", "Beta"))
        val planned = ArrayList<SpotifyJob>()
        val files = HashMap<String, ByteArray>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val plays = SavedPlays(own)
        val matcher = SongMatcher(SavedMatches(own), YouTubeSearch { query -> catalogue.filter { it.title in query } })
        val scheduler = object : JobScheduler {
            override fun runAt(job: SpotifyJob, timeMs: Long) = Unit.also { planned += job }

            override fun cancel(job: SpotifyJob) = Unit
        }
        val keeper = HistoryKeeper(
            plays,
            Statistics(music, own),
            matcher,
            scheduler,
            { name -> DownloadFile(name) { files.getValue(name).inputStream() } },
            scope,
        )

        /** Runs [start] and waits for its end. */
        suspend fun wait(start: HistoryKeeper.() -> Unit): Outcome? = withTimeout(60_000) {
            keeper.start()
            keeper.state.first { !it.busy && it.outcome != null }.outcome.also { keeper.refresh() }
        }

        suspend fun import(name: String, vararg rows: String): Outcome? {
            files[name] = "[${rows.joinToString()}]".toByteArray()
            return wait { import(listOf(name)) }
        }
    }

    private fun play(time: String, title: String, ms: Int = 200_000) =
        """{"ts":"${time}Z","ms_played":$ms,"master_metadata_track_name":"$title","master_metadata_album_artist_name":"Artist",""" +
            """"spotify_track_uri":"spotify:track:x","reason_end":"trackdone"}"""

    private fun test(run: suspend (App) -> Unit) = withDatabase { own, folder ->
        val app = App(own, folder)
        try {
            run(app)
        } finally {
            app.scope.cancel()
            app.music.close()
        }
    }

    private val year = arrayOf(
        play("2024-07-01T10:00:30", "Alpha"),
        play("2024-07-02T10:00:30", "Alpha"),
        play("2024-07-01T10:05:10", "Beta", ms = 60_000),
        play("2024-07-01T10:06:10", "Beta", ms = 20_000),
        play("2024-07-03T10:00:00", "Zeta"),
    )

    @Test
    fun `imported plays count in the statistics`() = test { app ->
        assertEquals(Outcome.Imported, app.import("endsong_0.json", *year))
        assertEquals(listOf(SpotifyJob.PlaceHistory), app.planned)
        app.keeper.place()

        val top = app.dao.queryTopPlayedSongsInRange(begin, end)
        assertEquals(listOf(Triple("va", 2, 400L), Triple("vb", 1, 60L)), top.map { Triple(it.videoId, it.playCount, it.totalListeningTime) })
        assertEquals(listOf("channel" to 3), app.dao.queryTopArtistsInRange(begin, end).map { it.channelId to it.playCount })
        assertEquals("album", app.dao.queryTopAlbumsInRange(begin, end).single().albumBrowseId)
        assertEquals(3, app.dao.getPlaybackEventCountInRange(LocalDateTime(2024, 6, 1, 0, 0), LocalDateTime(2024, 8, 1, 0, 0)))
        assertEquals(460, app.dao.getTotalListeningTimeInSeconds())

        val song = assertNotNull(app.dao.getSong("va"))
        assertEquals("Alpha", song.title)
        assertEquals(listOf("Artist"), song.artistName)

        val import = app.keeper.state.value.imports.single()
        assertEquals(listOf(5, 3, 1, 1), listOf(import.report.added, import.counted, import.tooShort, import.waiting))
        assertEquals(listOf("Zeta" to 1), app.keeper.unmatched().map { it.title to it.plays })
    }

    @Test
    fun `imported plays stay out of everything that follows this device's own plays`() = test { app ->
        // Alive as in the app, with settings that fail the test when they are asked for a scrobbling account.
        Scrobbler(TestSettings().manager) { error("scrobbled $it") }
        app.dao.insertPlaybackWithArtists("own", listOf("own-channel"), null, 100, 100, "own-play")
        app.import("endsong_0.json", *year)
        app.keeper.place()
        assertEquals(4, app.dao.getTotalPlaybackEventCount())

        assertEquals(listOf("own"), app.dao.getPlaybackEventsByOffset(offset = 0, limit = 100).map { it.videoId }, "Recently played")
        assertEquals(listOf("own"), app.dao.getSongPlaysSince(begin).map { it.videoId }, "Smart downloads")
        // The three ways a play gets into library sync: SyncSnapshot's two questions and the change log.
        assertEquals(listOf("own-play"), app.sync.ownEventSyncIdsSince(begin), "library sync")
        assertTrue(app.sync.eventsWithoutSyncId(begin).isEmpty(), "library sync")
        assertTrue(app.sync.pending(100).isEmpty(), "library sync")

        val song = assertNotNull(app.dao.getSong("va"))
        assertEquals(2024, song.inLibrary.year, "Recently added")
        assertEquals(0, song.totalPlayTime, "Most played")
        assertNull(song.favoriteAt)
        assertNull(song.downloadedAt)
    }

    @Test
    fun `importing again adds nothing`() = test { app ->
        app.import("endsong_0.json", *year)
        app.keeper.place()
        assertEquals(Outcome.NothingNew, app.import("endsong_0.json", *year))
        app.keeper.place()
        assertEquals(3, app.dao.getTotalPlaybackEventCount())
        assertEquals(1, app.keeper.state.value.imports.size)
        assertEquals(Outcome.NoHistory, app.import("Userdata.json"))
        assertEquals(1, app.keeper.state.value.imports.size)
    }

    @Test
    fun `an import is undone whole, and only it`() = test { app ->
        app.dao.insertPlaybackWithArtists("own", listOf("own-channel"), null, 100, 100, "own-play")
        app.import("endsong_0.json", play("2023-01-01T10:00:00", "Beta"))
        app.import("endsong_1.json", *year)
        app.keeper.place()
        assertEquals(5, app.dao.getTotalPlaybackEventCount())
        // Alpha is in a playlist by now, so its song stays.
        val playlist = app.dao.insertLocalPlaylist(LocalPlaylistEntity(title = "Mine"))
        app.dao.insertPairSongLocalPlaylist(PairSongLocalPlaylist(playlistId = playlist, songId = "va", position = 0, inPlaylist = now()))

        val (second, first) = app.keeper.state.value.imports
        assertEquals(Outcome.Undone, app.wait { undo(second.id) })
        assertEquals(setOf("own", "vb"), app.dao.queryTopPlayedSongsInRange(begin, end).map { it.videoId }.toSet())
        assertEquals(2, app.dao.getTotalPlaybackEventCount())
        assertEquals(2, app.dao.getTotalEventArtistCount())
        assertEquals(listOf(first.id), app.keeper.state.value.imports.map { it.id })
        assertNotNull(app.dao.getSong("vb"))

        app.wait { undo(first.id) }
        assertEquals(listOf("own"), app.dao.queryTopPlayedSongsInRange(begin, end).map { it.videoId })
        assertNull(app.dao.getSong("vb"), "nothing uses it any more")
        assertNotNull(app.dao.getSong("va"))
        assertTrue(app.keeper.state.value.imports.isEmpty())

        assertEquals(Outcome.Imported, app.import("endsong_1.json", *year), "it can be imported again")
        app.keeper.place()
        assertEquals(4, app.dao.getTotalPlaybackEventCount())
    }

    @Test
    fun `a song the app already knew keeps its row`() = test { app ->
        val known = song("va", "My Alpha").toTrack().toSongEntity().copy(liked = true)
        app.dao.insertSong(known)
        app.import("endsong_0.json", *year)
        app.keeper.place()
        assertEquals("My Alpha", app.dao.getSong("va")?.title)
        app.wait { undo(app.keeper.state.value.imports.single().id) }
        assertEquals(true, app.dao.getSong("va")?.liked)
    }

    @Test
    fun `a correction moves counted plays, and undo still finds them`() = test { app ->
        app.import("endsong_0.json", *year)
        app.keeper.place()
        app.keeper.choose(app.keeper.unmatched().single().key, song("vz", "Zeta"))
        assertEquals(4, app.dao.getTotalPlaybackEventCount())
        assertTrue(app.keeper.unmatched().isEmpty())
        val alpha = app.plays.between(0, Long.MAX_VALUE).first { it.nameKey == "alpha" }.songKey
        app.keeper.choose(alpha, song("other", "Alpha"))
        assertEquals(setOf("other", "vb", "vz"), app.dao.queryTopPlayedSongsInRange(begin, end).map { it.videoId }.toSet())

        app.wait { undo(app.keeper.state.value.imports.single().id) }
        assertEquals(0, app.dao.getTotalPlaybackEventCount())
        assertNull(app.dao.getSong("other"))
    }

    @Test
    fun `the zip as Spotify sends it, with a damaged file in it`() = test { app ->
        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use {
            it.putNextEntry(ZipEntry("Spotify Extended Streaming History/Streaming_History_Audio_2024_0.json"))
            it.write("[${year.joinToString()}]".toByteArray())
            it.putNextEntry(ZipEntry("Spotify Extended Streaming History/Streaming_History_Audio_2024_1.json"))
            it.write("[{".toByteArray())
        }
        app.files["my_data.zip"] = zip.toByteArray()
        assertEquals(Outcome.Imported, app.wait { import(listOf("my_data.zip")) })
        val import = app.keeper.state.value.imports.single()
        assertEquals("my_data.zip", import.files)
        assertEquals(listOf("Streaming_History_Audio_2024_1.json"), import.report.damagedFiles)
        assertEquals(5, import.report.added)
    }

    @Test
    fun `a file that can't be opened is reported`() = test { app ->
        assertEquals(Outcome.Failed, app.wait { import(listOf("gone.json")) })
        assertTrue(app.keeper.state.value.imports.isEmpty())
    }
}

private fun song(id: String, title: String) =
    YouTubeSong(id, title, listOf(YouTubeArtist("Artist", "channel")), 200_000, "album", "Album", "https://image")
