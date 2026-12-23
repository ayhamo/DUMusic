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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.simpmusic.fork.sources.account.AccountStore
import org.simpmusic.fork.sources.account.Secret
import org.simpmusic.fork.sources.account.SourceAccount
import org.simpmusic.fork.sources.model.SourceKey
import java.io.Closeable
import java.io.File
import java.io.IOException

/** Opens the device's own music: `deviceMediaStore(context)` on Android, `deviceFolders` on a PC. */
fun interface DeviceSource {
    fun open(account: SourceAccount, indexFile: File): MusicSource
}

/**
 * What the user typed to add a source. [address] is whatever fits the [kind]; [folders] are for the PC's
 * own files. [secret] is the password, and for Plex the token of a [org.simpmusic.fork.sources.plex.PlexServer].
 */
class SourceLogin(
    val kind: SourceKind,
    val name: String,
    val address: String = "",
    val username: String = "",
    val secret: Secret = Secret(""),
    val folders: List<String> = emptyList(),
)

/** [source] is null when its password or token is gone and the user has to sign in again. */
class AddedSource(val account: SourceAccount, val source: MusicSource?)

/**
 * All sources the user has added, each opened once. Empty until they add one, so nothing here reads
 * files or uses the network by itself.
 *
 * @param folder for what the sources keep between app starts: scan results and plays not yet sent
 * @param http the app's own client, for its proxy and DNS. It must not log requests: they hold logins
 */
class Sources(private val store: AccountStore, folder: File, http: OkHttpClient, device: DeviceSource) : Closeable {
    private val opener = SourceOpener(folder, http, device)
    private val lock = Mutex()
    private val open = LinkedHashMap<String, MusicSource>()

    suspend fun all(): List<AddedSource> = lock.withLock { store.all().map { AddedSource(it, opened(it)) } }

    /** The source that [key] is from, or null when it was removed or needs a new login. */
    suspend fun of(key: SourceKey): MusicSource? = lock.withLock {
        open[key.source] ?: store.all().find { it.id == key.source }?.let { opened(it) }
    }

    /**
     * Tries [login] out and keeps it when it works; else nothing changes. [replaces] is the account it is
     * a new address or password for: it keeps its id, so every playlist and queue with its songs still works.
     */
    suspend fun add(login: SourceLogin, replaces: SourceAccount? = null): MusicSource {
        // A share is also closed there, and Android allows no network on the main thread.
        val (account, secret) = withContext(Dispatchers.IO) { opener.signIn(login, replaces) }
        return lock.withLock {
            saving { store.save(account, secret) }
            close(account.id)
            opener.open(account, secret).also { open[account.id] = it }
        }
    }

    /** Forgets the account and everything kept for it. The music itself stays where it is. */
    suspend fun remove(id: String): Unit = lock.withLock {
        saving { store.remove(id) }
        close(id)
        opener.filesOf(id).forEach { it.delete() }
    }

    /** A share says goodbye to its server, which is no work for the main thread. */
    private suspend fun close(id: String) {
        val source = open.remove(id) ?: return
        withContext(NonCancellable + Dispatchers.IO) { source.close() }
    }

    private inline fun saving(action: () -> Unit) = try {
        action()
    } catch (e: IOException) {
        throw SourceException(Problem.Space, "That couldn't be saved on this device", e.javaClass.simpleName)
    }

    private suspend fun opened(account: SourceAccount): MusicSource? =
        open[account.id] ?: store.secret(account.id)?.let { opener.open(account, it) }?.also { open[account.id] = it }

    override fun close() {
        open.values.forEach { it.close() }
        open.clear()
    }
}
