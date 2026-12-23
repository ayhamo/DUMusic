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
            app.koin.get<SpotifyHistory>()
            app.koin.get<SpotifySync>()
            assertSame<Any>(app.koin.get<Jobs>(), app.koin.get<JobScheduler>())
        } finally {
            app.close()
            music.close()
        }
    }
}
