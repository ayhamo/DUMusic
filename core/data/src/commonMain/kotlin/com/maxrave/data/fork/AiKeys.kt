/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.maxrave.data.dataStore.DataStoreManagerImpl
import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** SimpMusic keeps one key for whichever AI provider is selected, under this name. */
internal val SHARED_AI_KEY = stringPreferencesKey("ai_gemini_api_key")

/** Where the key of [provider] is kept: one each, so switching never sends a key to another provider. */
internal fun aiKeyOf(provider: String): Preferences.Key<String> = stringPreferencesKey("ai_api_key_$provider")

/**
 * Hands the one shared key to the provider selected now, before anyone reads the settings. Runs at every
 * start, as a restored backup can bring a shared key back; without one it writes nothing.
 */
internal fun DataStore<Preferences>.withOwnAiKeys(): DataStore<Preferences> =
    also { store ->
        runBlocking(Dispatchers.IO) {
            runCatching { if (SHARED_AI_KEY in store.data.first()) store.edit { it.moveSharedAiKey() } }
        }
    }

internal fun MutablePreferences.moveSharedAiKey() {
    val shared = this[SHARED_AI_KEY] ?: return
    remove(SHARED_AI_KEY)
    val provider = this[DataStoreManagerImpl.AI_PROVIDER] ?: DataStoreManager.AI_PROVIDER_GEMINI
    // Kilo takes no key, so one stored beside it belongs to a provider nobody can name.
    if (shared.isNotEmpty() && provider != DataStoreManager.AI_PROVIDER_KILO) this[aiKeyOf(provider)] = shared
}
