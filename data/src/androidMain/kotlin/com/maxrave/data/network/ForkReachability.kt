/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.network

import com.maxrave.ktorext.getEngine
import com.maxrave.ktorext.network.AppNetwork
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** On the app's own engine (OkHttp with applyAppNetwork), so the request takes the user's proxy and Secure DNS. */
private val client by lazy {
    HttpClient(getEngine()) {
        expectSuccess = false
        followRedirects = false
    }
}

/** Whether YouTube can be reached at all: without that, a song that fails says nothing about the song. */
internal suspend fun canReachYouTube(): Boolean {
    if (AppNetwork.current.offlineOnly) return false
    return withContext(Dispatchers.IO) {
        try {
            // Any answer will do.
            withTimeoutOrNull(5_000) { client.get("https://music.youtube.com/generate_204") } != null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
}
