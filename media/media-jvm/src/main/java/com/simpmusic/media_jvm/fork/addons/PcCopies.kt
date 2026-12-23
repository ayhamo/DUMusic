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
package com.simpmusic.media_jvm.fork.addons

import com.maxrave.domain.repository.StreamRepository
import com.simpmusic.media_jvm.download.getDownloadPath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import org.simpmusic.fork.addonplay.AddonSystem
import org.simpmusic.fork.addonplay.play.ReadyCopy
import java.io.File

/** Chooses between a copy and YouTube's audio whenever the app opens a song. */
class PcCopies(internal val system: AddonSystem, private val streams: StreamRepository) {
    internal val relay by lazy { CopyRelay(system.http, system::renew) }

    /** The copy that is ready for [videoId], or null when the usual source is right. */
    internal fun readyFor(videoId: String): ReadyCopy? = system.readyFor(videoId)

    internal fun attach(
        deck: PcDeck,
        scope: CoroutineScope,
        audioUrl: suspend (videoId: String) -> String?,
    ) = PcAddonPlayer(deck, this, scope).also { system.attach(it, PcSoundReader(relay, audioUrl)) }

    internal suspend fun isDownloaded(videoId: String): Boolean =
        withContext(Dispatchers.IO) { File(getDownloadPath()).list()?.any { videoId in it } == true }

    internal suspend fun youtubeKbps(videoId: String): Int? =
        withContext(Dispatchers.IO) { streams.getNewFormat(videoId).firstOrNull()?.bitrate?.let { it / 1000 }?.takeIf { it > 0 } }
}
