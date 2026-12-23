/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.account

import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.inTemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class AccountStoreTest {
    private val account = SourceAccount("smb-1", SourceKind.Smb, "NAS", "smb://nas/m", "me")

    @Test
    fun `keeps accounts, and secrets only encrypted`() = inTemporaryFolder { folder ->
        val file = File(folder, "accounts.json")
        val cipher = pcSecretCipher(File(folder, "key"))
        FileAccountStore(file, cipher).run {
            save(account, Secret("pässword"))
            save(account.copy(id = "b"), Secret("x"))
            save(account.copy(name = "New"), Secret("pässword"))
        }
        assertFalse("pässword" in file.readText())

        val again = FileAccountStore(file, cipher)
        assertEquals(listOf("New", "NAS"), again.all().map { it.name })
        assertEquals("pässword", again.secret("smb-1")?.value)
        again.remove("smb-1")
        assertNull(again.secret("smb-1"))
        assertEquals("b", again.all().single().id)
    }

    @Test
    fun `a secret from another device is gone, not a crash`() = inTemporaryFolder { folder ->
        val file = File(folder, "accounts.json")
        FileAccountStore(file, AesGcm { key(1) }).save(account, Secret("x"))
        val moved = FileAccountStore(file, AesGcm { key(2) })
        assertNull(moved.secret("smb-1"))
        assertEquals(1, moved.all().size)
        file.writeText("{")
        assertEquals(0, moved.all().size)
    }

    @Test
    fun `AES never gives the same result twice`() {
        val cipher = AesGcm { key(1) }
        val plain = "x".encodeToByteArray()
        val (one, two) = cipher.encrypt(plain) to cipher.encrypt(plain)
        assertFalse(one.contentEquals(two))
        assertContentEquals(plain, cipher.decrypt(one))
        assertNull(cipher.decrypt(one.also { it[it.size - 1]++ }))
        assertNull(cipher.decrypt(ByteArray(3)))
    }

    @Test
    fun `ids depend on the account alone`() {
        val id = SourceAccount.idFor(SourceKind.Navidrome, "http://a", "Me")
        assertEquals(id, SourceAccount.idFor(SourceKind.Navidrome, "http://a", "me"))
        assertNotEquals(id, SourceAccount.idFor(SourceKind.Navidrome, "http://a", "you"))
        assertEquals("navidrome-", id.take(10))
    }

    @Test
    fun `a secret doesn't show itself`() = assertEquals("Secret", "${Secret("pw")}")

    private fun key(seed: Int) = javax.crypto.spec.SecretKeySpec(ByteArray(32) { seed.toByte() }, "AES")
}
