/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.account

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.simpmusic.fork.sources.files.replaceWith
import java.io.File
import java.util.Base64

/** Where accounts and their secrets are kept. */
interface AccountStore {
    suspend fun all(): List<SourceAccount>

    /** Null when there is none, or when it can't be read any more: then the user has to sign in again. */
    suspend fun secret(id: String): Secret?

    /** Adds [account], or replaces the one with its id. */
    suspend fun save(account: SourceAccount, secret: Secret)

    suspend fun remove(id: String)
}

/** Makes secrets unreadable for anyone who only has the file. */
interface SecretCipher {
    fun encrypt(plain: ByteArray): ByteArray

    /** Null when it was encrypted on another device or by another user. */
    fun decrypt(encrypted: ByteArray): ByteArray?
}

/** Keeps the accounts as JSON in [file], each secret encrypted by [cipher]. */
class FileAccountStore(private val file: File, private val cipher: SecretCipher) : AccountStore {
    @Serializable
    private class Content(val accounts: List<SourceAccount> = emptyList(), val secrets: Map<String, String> = emptyMap())

    private val lock = Mutex()

    override suspend fun all(): List<SourceAccount> = locked { load().accounts }

    override suspend fun secret(id: String): Secret? = locked {
        load().secrets[id]?.let { cipher.decrypt(Base64.getDecoder().decode(it)) }?.let { Secret(it.decodeToString()) }
    }

    override suspend fun save(account: SourceAccount, secret: Secret) = locked {
        val old = load()
        val encrypted = Base64.getEncoder().encodeToString(cipher.encrypt(secret.value.encodeToByteArray()))
        val place = old.accounts.indexOfFirst { it.id == account.id }
        val accounts = if (place < 0) old.accounts + account else old.accounts.toMutableList().also { it[place] = account }
        save(Content(accounts, old.secrets + (account.id to encrypted)))
    }

    override suspend fun remove(id: String) = locked {
        val old = load()
        save(Content(old.accounts.filterNot { it.id == id }, old.secrets - id))
    }

    private suspend fun <T> locked(action: () -> T): T = lock.withLock { withContext(Dispatchers.IO) { action() } }

    private fun load(): Content {
        if (!file.exists()) return Content()
        return try {
            JSON.decodeFromString(Content.serializer(), file.readText())
        } catch (_: SerializationException) {
            Content() // damaged: adding the accounts again is the only way on
        }
    }

    private fun save(content: Content) = file.replaceWith(JSON.encodeToString(Content.serializer(), content))

    private companion object {
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
