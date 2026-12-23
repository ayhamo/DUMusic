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
package org.simpmusic.fork.ownmusic.radio

import com.maxrave.domain.data.player.LiveStreamRegistry
import com.maxrave.domain.fork.StationTitles
import okhttp3.OkHttpClient
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.media.OpenedBytes
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceStation
import java.util.concurrent.ConcurrentHashMap

/** Plays the internet radio stations of the user's servers. */
class OwnRadio(
    client: OkHttpClient,
    private val offline: () -> Boolean = { false },
    private val sourceOf: suspend (SourceKey) -> MusicSource?,
) {
    private val web = StationWeb(client)
    private val known = ConcurrentHashMap<SourceKey, SourceStation>()

    /** The address of station [key]. A saved queue may ask for one before any list was opened. */
    suspend fun find(key: SourceKey): SourceStation {
        if (offline()) throw SourceException(Problem.Unreachable, "Radio needs the internet, and Downloaded music only is on")
        val station = known[key] ?: load(key)
        LiveStreamRegistry.recordLiveStatus(key.toString(), isLive = true)
        return station
    }

    /** Blocks while it connects; [find] the station first. The bytes have no end and only one place to begin: now. */
    fun open(key: SourceKey): OpenedBytes {
        val station = known[key] ?: throw gone()
        val id = key.toString()
        var type: String? = null
        val input = try {
            StationInput {
                val opened = web.open(station.streamUrl)
                type = opened.type
                if (opened.titles == null) opened.input else IcyInput(opened.input, opened.titles) { StationTitles.tell(id, it) }
            }
        } catch (e: SourceException) {
            known.remove(key) // its address may have changed on the server
            throw e
        }
        return OpenedBytes(input, length = null, type, seekable = false)
    }

    private suspend fun load(key: SourceKey): SourceStation {
        val source = sourceOf(key) ?: throw SourceException(Problem.Login, "This source was removed, or needs you to sign in again")
        source.radio?.stations().orEmpty().forEach { known[it.key] = it }
        return known[key] ?: throw gone()
    }

    private fun gone() = SourceException(Problem.NotFound, "That station isn't on your server any more")
}
