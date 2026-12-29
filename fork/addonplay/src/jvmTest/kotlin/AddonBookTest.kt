/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay

import com.maxrave.domain.fork.addons.AddonAgent
import com.maxrave.domain.fork.addons.AddonLimits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.simpmusic.fork.addonplay.store.AddonBook
import org.simpmusic.fork.addonplay.store.AddonFile
import org.simpmusic.fork.addonplay.store.LimitFile
import org.simpmusic.fork.addons.AddonResolver
import org.simpmusic.fork.addons.limits.LimitChoice
import org.simpmusic.fork.addons.limits.LimitMemory
import org.simpmusic.fork.addons.net.UserAgents
import org.simpmusic.fork.sources.account.SecretCipher
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AddonBookTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val net = MockAddons()
    private val scope = CoroutineScope(Dispatchers.Default)

    /** Not a real cipher: enough to see that the file holds no readable address. */
    private class Flip(private val with: Int) : SecretCipher {
        override fun encrypt(plain: ByteArray) = byteArrayOf(with.toByte()) + plain.map { (it.toInt() xor with).toByte() }

        override fun decrypt(encrypted: ByteArray) =
            encrypted.drop(1).map { (it.toInt() xor with).toByte() }.toByteArray().takeIf { encrypted[0] == with.toByte() }
    }

    init {
        net.json("one.example/$KEY/manifest.json", manifest("One"))
        net.json("two.example/manifest.json", manifest("Two"))
    }

    @After
    fun close() = scope.cancel()

    private val list get() = File(folder.root, "addons.json")

    private fun book(cipher: SecretCipher = Flip(7)): AddonBook {
        val limits = LimitFile(File(folder.root, "limits.json"), scope)
        return AddonBook(AddonFile(list, cipher), limits, AddonResolver(net.client, scope, limits), scope)
    }

    @Test
    fun `an addon is added, kept and read again without its address showing`() = runBlocking {
        val book = book()
        assertNull(book.add("https://one.example/$KEY/manifest.json"))
        val row = book.addons.value.single()
        assertEquals("One", row.name)
        assertEquals("one.example", row.host)
        assertEquals(listOf("flac", "mp3"), row.qualities.map { it.value })
        assertFalse(KEY in list.readText())
        assertFalse(KEY in row.toString())

        val again = book()
        withTimeout(5000) { while (again.active.value.isEmpty()) delay(5) }
        assertEquals("https://one.example/$KEY", again.active.value.single().addon.base)
    }

    @Test
    fun `the same addon is not added twice`() = runBlocking {
        val book = book()
        assertNull(book.add("https://one.example/$KEY"))
        assertNotNull(book.add("https://one.example/$KEY/manifest.json"))
        assertNotNull(book.add("https://ONE.example/$KEY"))
        assertEquals(1, book.addons.value.size)
        // Another key.
        assertNull(book.add("https://one.example/$KEY/manifest.json?user=2"))
        assertEquals(2, book.addons.value.size)
    }

    @Test
    fun `a manifest that is gone for now wipes nothing`() = runBlocking {
        val book = book()
        book.add("https://one.example/$KEY")
        val id = book.addons.value.single().id
        book.setQuality(id, "mp3")
        val before = book.addons.value
        net.on("one.example/$KEY/manifest.json") { null }
        val said = assertNotNull(book.refresh(id))
        assertFalse(KEY in said)
        assertEquals(before, book.addons.value)
    }

    @Test
    fun `an addon that never had a manifest is refreshed without a word`() = runBlocking {
        net.json("bare.example/search", """{"tracks":[]}""")
        val book = book()
        assertNull(book.add("https://bare.example"))
        assertNull(book.refresh(book.addons.value.single().id))
    }

    @Test
    fun `an addon that gave a manifest is known to have one`() = runBlocking {
        net.json("bare.example/search", """{"tracks":[]}""")
        val book = book()
        assertNull(book.add("https://two.example"))
        assertNull(book.add("https://bare.example"))
        assertEquals(listOf(true, false), book.active.value.map { it.addon.hasManifest })
    }

    @Test
    fun `a manifest in a file of another name is not expected again`() = runBlocking {
        net.json("bare.example/search", """{"tracks":[]}""")
        net.json("bare.example/addon.json", manifest("Bare"))
        val book = book()
        assertNull(book.add("https://bare.example/addon.json"))
        assertEquals("Bare", book.active.value.single().name)
        assertFalse(book.active.value.single().addon.hasManifest)
        assertNull(book.refresh(book.addons.value.single().id))
    }

    @Test
    fun `an addon saved before the flag is known by the manifest it gives`() = runBlocking {
        book().add("https://two.example")
        val old = list.readText().replace(Regex(""",\s*"hasManifest":\s*true"""), "")
        assertFalse("hasManifest" in old)
        list.writeText(old)

        val book = book()
        withTimeout(5000) { while (book.active.value.isEmpty()) delay(5) }
        assertFalse(book.active.value.single().addon.hasManifest)
        assertNull(book.refresh(book.addons.value.single().id))
        assertTrue(book.active.value.single().addon.hasManifest)
    }

    @Test
    fun `what can't be an addon is refused in words without the address`() = runBlocking {
        val book = book()
        assertNotNull(book.add(""))
        assertNotNull(book.add("http://one.example/$KEY"))
        assertNotNull(book.add("https://127.0.0.1/$KEY"))
        val none = book.add("https://nothing.example/$KEY")
        assertNotNull(none)
        assertFalse(KEY in none)
        assertTrue(book.addons.value.isEmpty())
    }

    @Test
    fun `order, switch and the other choices reach the resolver`() = runBlocking {
        val book = book()
        book.add("https://one.example/$KEY")
        book.add("https://two.example")
        val (one, two) = book.addons.value.map { it.id }
        book.setOrder(listOf(two, one))
        assertEquals(listOf("Two", "One"), book.active.value.map { it.name })
        book.setQuality(one, "mp3")
        book.setAgent(one, AddonAgent.EDGE)
        book.setLimits(one, AddonLimits.GENTLE)
        book.setEnabled(two, false)
        val active = book.active.value.single().addon
        assertEquals("mp3", active.quality)
        assertEquals(UserAgents.EDGE, active.userAgent)
        assertEquals(LimitChoice.GENTLE, active.limits)
        book.setChoice("song", one)
        book.remove(one)
        assertTrue(book.active.value.isEmpty())
        assertNull(book.choice("song"))
    }

    @Test
    fun `addons that can't be written stay as they were`() = runBlocking {
        val book = book()
        assertNull(book.add("https://one.example/$KEY"))
        val id = book.addons.value.single().id
        // Where the new text is written first.
        val inTheWay = File(folder.root, "addons.json.new").apply { mkdir() }
        book.setEnabled(id, false)
        book.setChoice("song", id)
        book.setAtmos(true)
        book.remove(id)
        assertNotNull(book.add("https://two.example"))
        assertTrue(book.addons.value.single().enabled)
        assertFalse(book.atmos.value)
        assertNull(book.choice("song"))

        inTheWay.delete()
        book.setEnabled(id, false)
        assertFalse(book.addons.value.single().enabled)
    }

    @Test
    fun `a file that can't be read ends nothing and is not written over`() = runBlocking {
        list.mkdir()
        val book = book()
        delay(200)
        assertTrue(scope.isActive)
        assertNull(book.choice("song"))
        assertNotNull(book.add("https://one.example/$KEY"))
        assertTrue(list.isDirectory)
    }

    @Test
    fun `a key store that fails is told in words`() = runBlocking {
        val broken = object : SecretCipher {
            override fun encrypt(plain: ByteArray): ByteArray = throw IllegalStateException("key store")

            override fun decrypt(encrypted: ByteArray): ByteArray? = throw IllegalStateException("key store")
        }
        book().add("https://one.example/$KEY")
        val book = book(broken)
        withTimeout(5000) { while (book.addons.value.isEmpty()) delay(5) }
        assertNotNull(book.add("https://two.example"))
        assertFalse(book.addons.value.single().usable)
        assertTrue(scope.isActive)
    }

    @Test
    fun `no address is locked or unlocked on the caller's thread`() = runBlocking {
        val used = CopyOnWriteArrayList<Thread>()
        val flip = Flip(7)
        val book = book(object : SecretCipher {
            override fun encrypt(plain: ByteArray) = flip.encrypt(plain).also { used += Thread.currentThread() }

            override fun decrypt(encrypted: ByteArray) = flip.decrypt(encrypted).also { used += Thread.currentThread() }
        })
        assertNull(book.add("https://one.example/$KEY"))
        val id = book.addons.value.single().id
        used.clear()

        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { screen ->
            withContext(screen) {
                val caller = Thread.currentThread()
                book.setEnabled(id, false)
                book.setQuality(id, "mp3")
                assertNull(book.add("https://two.example"))
                assertNull(book.refresh(id))
                assertTrue(used.isNotEmpty())
                assertFalse(caller in used)
            }
        }
    }

    @Test
    fun `an address from another device has to be added again`() = runBlocking {
        book(Flip(7)).add("https://one.example/$KEY")
        val moved = book(Flip(9))
        withTimeout(5000) { while (moved.addons.value.isEmpty()) delay(5) }
        assertFalse(moved.addons.value.single().usable)
        assertTrue(moved.active.value.isEmpty())
    }

    @Test
    fun `request counts outlive the app`() = runBlocking {
        val file = File(folder.root, "limits.json")
        LimitFile(file, scope).save("a", LimitMemory(listOf(1, 2), 3, 4))
        withTimeout(5000) { while (!file.exists()) delay(5) }
        assertEquals(LimitMemory(listOf(1, 2), 3, 4), LimitFile(file, scope).load("a"))
    }

    @Test
    fun `with no addon nothing is asked`() = runBlocking {
        book()
        delay(100)
        assertTrue(net.asked.isEmpty())
        assertFalse(list.exists())
    }

    private fun manifest(name: String) =
        """{"id":"$name","name":"$name","version":"1","resources":["search","stream"],
           "settings":[{"key":"quality","options":[{"value":"flac","label":"FLAC"},{"value":"mp3","label":"MP3"}]}]}"""

    private companion object {
        const val KEY = "sEcReTkEy"
    }
}
