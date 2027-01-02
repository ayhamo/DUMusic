/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.bridge.fork

import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.first

/** Which browser profile each saved YouTube account was imported from (BrowserProfile.key), a line for each. */
internal class BrowserProfiles(private val dataStore: DataStoreManager) {
    /** Null when the sign-in came any other way. */
    suspend fun of(email: String): String? = all()[email]

    suspend fun keep(email: String, profile: String?) {
        val before = all()
        val now = if (profile == null) before - email else before + (email to profile)
        if (now != before) dataStore.putString(KEY, now.entries.joinToString("\n") { "${it.key}\t${it.value}" })
    }

    private suspend fun all(): Map<String, String> =
        dataStore
            .getString(KEY)
            .first()
            .orEmpty()
            .lines()
            .filter { '\t' in it }
            .associate { it.substringBefore('\t') to it.substringAfter('\t') }

    private companion object {
        const val KEY = "fork_browser_profiles"
    }
}
