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
package org.simpmusic.fork.addonplay.store

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import org.simpmusic.fork.addons.limits.LimitMemory
import org.simpmusic.fork.addons.limits.LimitStore
import java.io.File
import java.io.IOException

/** The addons' request counts on disk, by the app's own ids: a service's hour doesn't restart with the app. */
internal class LimitFile(private val file: File, scope: CoroutineScope) : LimitStore {
    @Serializable
    private class Saved(val uncached: List<Long> = emptyList(), val perMinute: Int? = null, val learnedAt: Long = 0)

    private val known by lazy { read() }
    private val changed = Channel<Unit>(Channel.CONFLATED)

    init {
        // save() is called with a lock held, so the writing happens here.
        scope.launch {
            for (change in changed) {
                val text = synchronized(this@LimitFile) { JSON.encodeToString(SERIALIZER, known) }
                try {
                    file.replaceWith(text)
                } catch (_: IOException) {
                    // The counts stay right until the app closes; the next change writes them again.
                }
            }
        }
    }

    @Synchronized
    override fun load(addonId: String): LimitMemory? = known[addonId]?.let { LimitMemory(it.uncached, it.perMinute, it.learnedAt) }

    @Synchronized
    override fun save(addonId: String, memory: LimitMemory) {
        known[addonId] = Saved(memory.uncached, memory.learnedPerMinute, memory.learnedAt)
        changed.trySend(Unit)
    }

    @Synchronized
    fun forget(addonId: String) {
        if (known.remove(addonId) != null) changed.trySend(Unit)
    }

    private fun read(): MutableMap<String, Saved> = try {
        if (file.exists()) JSON.decodeFromString(SERIALIZER, file.readText()).toMutableMap() else HashMap()
    } catch (_: SerializationException) {
        HashMap()
    } catch (_: IOException) {
        HashMap()
    }

    private companion object {
        val SERIALIZER = MapSerializer(String.serializer(), Saved.serializer())
    }
}
