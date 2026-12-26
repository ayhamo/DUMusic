/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.maxrave.data.db.Converters
import com.maxrave.data.db.MusicDatabase
import com.maxrave.kotlinytmusicscraper.YouTube
import com.maxrave.spotify.Spotify
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.simpmusic.fork.spotify.JobScheduler
import org.simpmusic.fork.spotifyapp.jobs.Jobs
import java.io.File
import kotlin.test.Test
import kotlin.test.assertSame

class ModuleTest {
    /** Koin finds out only when the screen opens, otherwise. */
    @Test
    fun `everything the screens ask for can be made from what SimpMusic has`() = withDatabase { _, folder ->
        val music = Room.databaseBuilder<MusicDatabase>(File(folder, "music.db").absolutePath)
            .addTypeConverter(Converters())
            .setDriver(BundledSQLiteDriver())
            .build()
        val simpMusic = module {
            single { TestSettings().manager }
            single { music }
            single { music.getDatabaseDao() }
            single { YouTube() }
            single { Spotify() }
        }
        val app = koinApplication { modules(simpMusic, spotifyAppModule) }
        try {
            app.koin.get<SpotifyOptions>()
            app.koin.get<SpotifyLists>()
            app.koin.get<MusicLinks>()
            app.koin.get<SpotifyHistory>()
            app.koin.get<SpotifySync>()
            assertSame<Any>(app.koin.get<Jobs>(), app.koin.get<JobScheduler>())
        } finally {
            app.close()
            music.close()
        }
    }
}
