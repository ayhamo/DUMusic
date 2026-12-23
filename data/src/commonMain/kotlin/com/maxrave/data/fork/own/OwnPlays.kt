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
package com.maxrave.data.fork.own

import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.common.fork.isOwnSong
import com.maxrave.common.fork.isOwnStation
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.fork.OwnMusicLink
import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform
import kotlin.time.Clock

/** The user's servers, or null on iOS. */
internal fun ownMusicLink(): OwnMusicLink? = KoinPlatform.getKoinOrNull()?.getOrNull()

/** As much of a song as SimpMusic's own statistics want before they count it. */
private const val HEARD_PART = 0.2f

/** A song seen this close to its start is played anew. More than the time between two calls of `onProgress`. */
private const val NEW_PLAY_MS = 20_000L

internal fun isHeard(
    positionMs: Long,
    durationSeconds: Int,
): Boolean = durationSeconds > 0 && positionMs / (durationSeconds * 1000f) >= HEARD_PART

/** An own song, and not a radio station: listening to one is no play. */
private fun isCounted(id: String) = isOwnSong(id) && !isOwnStation(id.removePrefix(MERGING_DATA_TYPE.VIDEO))

/** Tells the servers of the user's own songs what plays and what was heard. */
internal class OwnPlays(
    private val scope: CoroutineScope,
    private val link: () -> OwnMusicLink? = ::ownMusicLink,
    private val history: () -> OwnHistory? = { KoinPlatform.getKoinOrNull()?.getOrNull() },
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private var shown: String? = null

    /** The song whose end was already told, until it plays from its start again. */
    private var ended: String? = null

    init {
        scope.launch { link()?.start() }
    }

    /** Every few seconds while [mediaId] plays. */
    fun onProgress(
        mediaId: String?,
        positionMs: Long,
    ) {
        if (mediaId?.removePrefix(MERGING_DATA_TYPE.VIDEO) != ended || positionMs < NEW_PLAY_MS) ended = null
        if (mediaId == shown) return
        shown = mediaId
        if (mediaId != null && isCounted(mediaId)) link()?.playing(mediaId.removePrefix(MERGING_DATA_TYPE.VIDEO))
    }

    /**
     * The player came to the end of [song]. No other song may follow, so the server is told now, and
     * [onListenEnded] doesn't tell it again. Not for a song that never played, such as one sought to its end.
     */
    fun onPlayerEnded(
        song: SongEntity?,
        positionMs: Long,
    ) {
        if (song == null || song.videoId == ended || shown?.removePrefix(MERGING_DATA_TYPE.VIDEO) != song.videoId) return
        if (!isCounted(song.videoId) || !isHeard(positionMs, song.durationSeconds)) return
        shown = null
        ended = song.videoId
        link()?.heard(song.videoId, now() - positionMs)
    }

    /** [song] played until [positionMs] and is over. */
    fun onListenEnded(
        song: SongEntity,
        positionMs: Long,
    ) {
        shown = null
        if (!isCounted(song.videoId) || !isHeard(positionMs, song.durationSeconds)) return
        if (song.videoId != ended) link()?.heard(song.videoId, now() - positionMs)
        history()?.let { history ->
            scope.launch(Dispatchers.Default) {
                try {
                    history.heard(song)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.w("OwnPlays", "Not counted on YouTube: ${e::class.simpleName}")
                }
            }
        }
    }
}
