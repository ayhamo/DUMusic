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

    suspend fun edit(change: (List<KeptList>) -> List<KeptList>) = writing.withLock {
        val new = change(state.value)
        if (new == state.value) return@withLock
        withContext(Dispatchers.IO) { file.replaceWith(JSON.encodeToString(Content.serializer(), Content(new))) }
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
