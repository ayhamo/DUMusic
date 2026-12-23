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
