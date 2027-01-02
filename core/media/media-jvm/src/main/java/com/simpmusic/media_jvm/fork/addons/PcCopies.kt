/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.addons

import com.maxrave.domain.fork.addons.MarkedExplicit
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
class PcCopies(internal val system: AddonSystem, private val streams: StreamRepository, private val marked: MarkedExplicit? = null) {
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

    internal suspend fun isExplicit(videoId: String): Boolean? = withContext(Dispatchers.IO) { marked?.of(videoId) }

    internal suspend fun youtubeKbps(videoId: String): Int? =
        withContext(Dispatchers.IO) { streams.getNewFormat(videoId).firstOrNull()?.bitrate?.let { it / 1000 }?.takeIf { it > 0 } }
}
