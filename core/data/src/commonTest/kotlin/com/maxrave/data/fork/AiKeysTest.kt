/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.maxrave.data.dataStore.DataStoreManagerImpl
import com.maxrave.data.librarysync.SyncedSettings
import com.maxrave.domain.manager.DataStoreManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class AiKeysTest {
    private fun moved(vararg pairs: Preferences.Pair<*>): MutablePreferences =
        mutablePreferencesOf(*pairs).apply { moveSharedAiKey() }

    @Test
    fun theSharedKeyGoesToTheSelectedProviderOnly() {
        val settings = moved(DataStoreManagerImpl.AI_PROVIDER to "openai", SHARED_AI_KEY to "old")
        assertEquals("old", settings[aiKeyOf("openai")])
        assertNull(settings[aiKeyOf("gemini")])
        assertNull(settings[SHARED_AI_KEY])
    }

    @Test
    fun withoutAChosenProviderItIsGeminis() {
        assertEquals("old", moved(SHARED_AI_KEY to "old")[aiKeyOf(DataStoreManager.AI_PROVIDER_GEMINI)])
    }

    @Test
    fun aSecondRunChangesNothing() {
        val settings = moved(SHARED_AI_KEY to "old")
        settings[DataStoreManagerImpl.AI_PROVIDER] = "openai"
        settings.moveSharedAiKey()
        assertNull(settings[aiKeyOf("openai")])
        assertEquals("old", settings[aiKeyOf("gemini")])
    }

    @Test
    fun kiloAndEmptyKeysLeaveNothingBehind() {
        assertEquals(1, moved(DataStoreManagerImpl.AI_PROVIDER to DataStoreManager.AI_PROVIDER_KILO, SHARED_AI_KEY to "old").asMap().size)
        assertEquals(0, moved(SHARED_AI_KEY to "").asMap().size)
    }

    @Test
    fun keysDoNotTravelBetweenDevices() {
        val providers = DataStoreManager.AI_PROVIDER_PRESETS.keys + listOf("gemini", "openai", "custom_openai")
        assertFalse(providers.any { aiKeyOf(it).name in SyncedSettings.KEYS })
    }
}
