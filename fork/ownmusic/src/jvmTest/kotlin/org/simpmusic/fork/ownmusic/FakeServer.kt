/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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

    /** Not running: whatever answers does so in its place. */
    var off = false

    override suspend fun check() {
        if (off) throw SourceException(Problem.Unreachable, "off")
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
