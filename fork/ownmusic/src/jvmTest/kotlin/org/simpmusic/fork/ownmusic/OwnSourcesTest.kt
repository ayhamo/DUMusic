/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.Scan
import org.simpmusic.fork.sources.ScanProgress
import org.simpmusic.fork.sources.ScanResult
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.SourceLogin
import org.simpmusic.fork.sources.Sources
import org.simpmusic.fork.sources.account.FileAccountStore
import org.simpmusic.fork.sources.account.SecretCipher
import org.simpmusic.fork.sources.media.LocationOpener
import org.simpmusic.fork.sources.media.MediaLocation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OwnSourcesTest {
    private val folder = Files.createTempDirectory("own-sources").toFile()
    private val scope = CoroutineScope(Dispatchers.Default)
    @Volatile
    private var scans = 0
    private var works = true

    /** Notes only that something was encrypted; the real ciphers have their own tests. */
    private val cipher = object : SecretCipher {
        override fun encrypt(plain: ByteArray) = plain.reversedArray()

        override fun decrypt(encrypted: ByteArray) = encrypted.reversedArray()
    }

    private fun own(): OwnSources {
        val http = OkHttpClient()
        val sources = Sources(FileAccountStore(folder.resolve("accounts.json"), cipher), folder, http, device = { account, _ -> Scanned(account.info) })
        return OwnSources(sources, OwnStreams(LocationOpener(http)) { sources.of(it) }, scope)
    }

    private suspend fun OwnSources.settled() =
        withTimeout(5_000) {
            while (scans == 0) delay(5)
            all.first { all -> all.none { it.scanning } }
        }

    @AfterTest
    fun clean() {
        scope.cancel()
        folder.deleteRecursively()
    }

    @Test
    fun aSourceIsAddedScannedKeptAndRemoved(): Unit = runBlocking {
        val first = own()
        first.start()
        assertEquals(emptyList(), first.all.value)
        first.add(SourceLogin(SourceKind.Device, "Mine", folders = listOf("/music")))
        assertEquals(listOf("Mine"), first.settled().map { it.account.name })

        val afterRestart = own()
        scans = 0
        afterRestart.start()
        val id = afterRestart.settled().single().account.id
        afterRestart.remove(id)
        assertEquals(emptyList(), afterRestart.all.value)
        assertEquals(emptyList(), own().also { it.start() }.all.value)
    }

    @Test
    fun aScanAlwaysEnds(): Unit = runBlocking {
        val own = own()
        val id = own.add(SourceLogin(SourceKind.Device, "Mine")).info.id
        repeat(300) {
            own.settled()
            scans = 0
            own.scan(id)
            withTimeout(5_000) { while (scans == 0) { own.scan(id); delay(1) } }
        }
        withTimeout(5_000) { own.all.first { all -> all.none { it.scanning } } }
    }

    @Test
    fun aLoginThatFailsChangesNothing(): Unit = runBlocking {
        val own = own()
        own.start()
        works = false
        assertFailsWith<SourceException> { own.add(SourceLogin(SourceKind.Device, "Mine")) }
        assertEquals(emptyList(), own.all.value)
    }

    @Test
    fun theFormStaysOpenUntilTheSourceIsAccepted(): Unit = runBlocking {
        val own = own()
        own.start()
        val adding = AddSource(own, PlexSignInFactory(OwnHttp(OkHttpClient())), scope)
        works = false
        adding.choose(SourceKind.Device, " Mine ", listOf("/music"))
        adding.save()
        val refused = withTimeout(5_000) { adding.form.first { !it.busy } }
        assertEquals("Not allowed", refused.problem)
        assertEquals(false, refused.done)

        works = true
        adding.save()
        withTimeout(5_000) { adding.form.first { it.done } }
        assertEquals(listOf("Mine"), own.all.value.map { it.account.name })
    }

    private inner class Scanned(override val info: SourceInfo) : MusicSource by TestSource({ MediaLocation.Local("file:/none", "1") }) {
        override suspend fun check() {
            if (!works) throw SourceException(Problem.Permission, "Not allowed")
        }

        override val scan = object : Scan {
            override val progress = MutableStateFlow(ScanProgress())
            override val changes: Flow<Unit>? = null

            override suspend fun run(): ScanResult {
                scans++
                return ScanResult(songs = 3, filesRead = 3)
            }
        }
    }
}
