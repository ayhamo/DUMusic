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

/** Which browser profile each saved YouTube account was imported from (BrowserProfile.key). */
internal class BrowserProfiles(private val dataStore: DataStoreManager) {
    /** Null when the sign-in came any other way. */
    suspend fun of(email: String): String? = dataStore.getString(key(email)).first()?.takeIf { it.isNotEmpty() }

    suspend fun keep(email: String, profile: String?) {
        if (profile != of(email)) dataStore.putString(key(email), profile.orEmpty())
    }

    private fun key(email: String) = "fork_browser_profile_$email"
}
