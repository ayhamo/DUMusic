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
package org.simpmusic.fork.ownmusic.kept

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.files.replaceWith
import java.io.File
import java.io.IOException

/** Remembers the kept lists in [file]. */
internal class KeptLists(private val file: File) {
    @Serializable
    private class Content(val lists: List<KeptList>)

    private val writing = Mutex()
    private val unreadable = File("$file.bad")
    private val state = MutableStateFlow(load())

    val all: StateFlow<List<KeptList>> = state.asStateFlow()

    /** False once the file couldn't be read: nobody knows then which songs are unneeded, so none may be deleted. */
    val areAllKnown: Boolean get() = !unreadable.exists()

    /** Throws a [SourceException], and changes nothing, when it can't be written down. */
    suspend fun edit(change: (List<KeptList>) -> List<KeptList>) = writing.withLock {
        val new = change(state.value)
        if (new == state.value) return@withLock
        withContext(Dispatchers.IO) {
            try {
                file.replaceWith(JSON.encodeToString(Content.serializer(), Content(new)))
            } catch (e: IOException) {
                throw SourceException(Problem.Space, "That couldn't be saved on this device", e.javaClass.simpleName)
            }
        }
        state.value = new
    }

    suspend fun clear() {
        edit { emptyList() }
        unreadable.delete()
    }

    private fun load(): List<KeptList> {
        if (!file.exists()) return emptyList()
        return try {
            JSON.decodeFromString(Content.serializer(), file.readText()).lists
        } catch (_: SerializationException) {
            setAside()
        } catch (_: IllegalArgumentException) {
            setAside()
        } catch (_: IOException) {
            setAside()
        }
    }

    private fun setAside(): List<KeptList> {
        file.copyTo(unreadable, overwrite = true)
        return emptyList()
    }

    private companion object {
        val JSON = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }
    }
}
