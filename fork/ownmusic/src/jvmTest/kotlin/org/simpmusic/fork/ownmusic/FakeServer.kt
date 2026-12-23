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
package org.simpmusic.fork.ownmusic

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.simpmusic.fork.sources.Favourites
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.PlayReports
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.SourceLogin
import org.simpmusic.fork.sources.Sources
import org.simpmusic.fork.sources.account.FileAccountStore
import org.simpmusic.fork.sources.account.SecretCipher
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SearchHits
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong
import java.io.File

/** A server in memory with hearts and plays, that can be out of reach. */
class FakeServer(private val hearts: Boolean = true) : MusicSource by TestSource({ error("not in this test") }) {
    override var info = SourceInfo("test", SourceKind.Device, "Test")
    @Volatile
    var problem: Problem? = null
    val liked = LinkedHashMap<String, Boolean>()
    val played = mutableListOf<Pair<String, Long>>()
    val shown = mutableListOf<String>()
    var waitingPlays = 0

    /** Runs while the server is still answering for a song. */
    var beforeAnswer: suspend () -> Unit = {}

    fun song(item: String) = SourceKey(info.id, ItemKind.Song, item)

    fun answer() {
        problem?.let { throw SourceException(it, "$it") }
    }

    override suspend fun song(key: SourceKey): SourceSong {
        answer()
        val now = liked[key.item] == true
        beforeAnswer()
        return SourceSong(key, "Song ${key.item}", favourite = now.takeIf { hearts })
    }

    override val favourites = if (!hearts) null else object : Favourites {
        override val kinds = setOf(ItemKind.Song)

        override suspend fun all() = SearchHits()

        override suspend fun set(item: SourceKey, favourite: Boolean) {
            answer()
            liked[item.item] = favourite
        }
    }

    override val plays = object : PlayReports {
        override val showsPlaying = true

        override suspend fun playing(song: SourceKey) {
            answer()
            shown += song.item
        }

        override suspend fun played(song: SourceKey, startedAtMs: Long) {
            played += song.item to startedAtMs
        }

        override suspend fun flush() = waitingPlays
    }

    /** The app's sources with this one added, and nothing else. */
    fun added(folder: File): Sources = runBlocking {
        val sources = Sources(FileAccountStore(folder.resolve("accounts.json"), NoCipher), folder, OkHttpClient(), device = { account, _ -> this@FakeServer.also { it.info = account.info } })
        sources.add(SourceLogin(SourceKind.Device, "Mine", folders = listOf("/music")))
        sources
    }

    private object NoCipher : SecretCipher {
        override fun encrypt(plain: ByteArray) = plain

        override fun decrypt(encrypted: ByteArray) = encrypted
    }
}
