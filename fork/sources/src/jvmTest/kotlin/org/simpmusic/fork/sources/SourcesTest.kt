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
package org.simpmusic.fork.sources

import okhttp3.OkHttpClient
import org.simpmusic.fork.sources.MockServer.Reply
import org.simpmusic.fork.sources.account.AccountStore
import org.simpmusic.fork.sources.account.Secret
import org.simpmusic.fork.sources.account.SourceAccount
import org.simpmusic.fork.sources.device.deviceFolders
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SourcesTest {
    private class MemoryStore : AccountStore {
        val accounts = LinkedHashMap<String, SourceAccount>()
        val secrets = HashMap<String, Secret>()

        override suspend fun all() = accounts.values.toList()

        override suspend fun secret(id: String) = secrets[id]

        override suspend fun save(account: SourceAccount, secret: Secret) {
            accounts[account.id] = account
            secrets[account.id] = secret
        }

        override suspend fun remove(id: String) {
            accounts -= id
            secrets -= id
        }
    }

    private val store = MemoryStore()

    private fun sources(folder: File) = Sources(store, File(folder, "data"), OkHttpClient(), deviceFolders)

    @Test
    fun `the device's music, from adding to removing`() = inTemporaryFolder { folder ->
        folder.put("music/a.flac", audio("full.flac"))
        val sources = sources(folder)
        assertEquals(0, sources.all().size)
        val added = sources.add(SourceLogin(SourceKind.Device, "PC", folders = listOf(File(folder, "music").path)))
        added.scan!!.run()
        val key = added.songs().items.single().key

        val restarted = sources(folder)
        assertEquals("Größe – 大", restarted.of(key)!!.song(key).title)
        assertSame(restarted.of(key), restarted.all().single().source)
        restarted.remove("device")
        assertNull(restarted.of(key))
        assertEquals(0, File(folder, "data").list()!!.size)
        assertTrue(File(folder, "music/a.flac").exists())
    }

    @Test
    fun `a wrong login changes nothing`() = inTemporaryFolder { folder ->
        MockServer { Reply(401) }.use { server ->
            assertProblem(Problem.Login) { sources(folder).add(SourceLogin(SourceKind.WebDav, "x", server.url, "me", Secret("no"))) }
            assertEquals(0, store.accounts.size)
        }
    }

    @Test
    fun `a new address keeps the id`() = inTemporaryFolder { folder ->
        val empty = """<multistatus xmlns="DAV:"></multistatus>"""
        MockServer { Reply(empty) }.use { server ->
            val sources = sources(folder)
            val first = sources.add(SourceLogin(SourceKind.WebDav, "x", "${server.url}/a/", " me", Secret("1")))
            assertEquals(first.info.id, sources.add(SourceLogin(SourceKind.WebDav, "x", "${server.url}/a", "me", Secret("1"))).info.id)
            val moved = sources.add(SourceLogin(SourceKind.WebDav, "x", "${server.url}/b", "me", Secret("2")), store.accounts.values.single())
            assertEquals(first.info.id, moved.info.id)
            assertEquals("${server.url}/b", store.accounts.values.single().address)
            assertEquals("2", store.secrets.values.single().value)
        }
    }

    @Test
    fun `a lost password leaves the account to sign in again`() = inTemporaryFolder { folder ->
        store.accounts["webdav-1"] = SourceAccount("webdav-1", SourceKind.WebDav, "x", "http://h", "me")
        val sources = sources(folder)
        assertNull(sources.all().single().source)
        assertNull(sources.of(SourceKey("webdav-1", ItemKind.Song, "a")))
        assertNotNull(sources.all().single().account)
    }

    @Test
    fun `only the token of a Jellyfin or Emby login is kept`() = inTemporaryFolder { folder ->
        val user = "00000000-0000-0000-0000-000000000009"
        val answer = """{"User":{"Id":"$user"},"AccessToken":"t0ken","Id":"$user","Items":[],"TotalRecordCount":0,"StartIndex":0}"""
        MockServer { Reply(200, answer.encodeToByteArray(), mapOf("Content-Type" to "application/json")) }.use { server ->
            for (kind in listOf(SourceKind.Jellyfin, SourceKind.Emby)) {
                val source = sources(folder).add(SourceLogin(kind, "x", "${server.url}/web/index.html#!/home", "me", Secret("pw")))
                val account = store.accounts.getValue(source.info.id)
                assertEquals(server.url to user, account.address to account.userId)
                assertNotNull(account.deviceId)
                assertEquals("t0ken", store.secrets.getValue(account.id).value)
            }
        }
    }
}
