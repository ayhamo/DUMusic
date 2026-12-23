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
package org.simpmusic.fork.sources.plays

import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.PlayReports
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.itemOf
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.subsonic.error.SubsonicException
import org.simpmusic.fork.subsonic.plays.FilePlayReportStore
import org.simpmusic.fork.subsonic.plays.PlayReport
import org.simpmusic.fork.subsonic.plays.PlayReportQueue
import org.simpmusic.fork.subsonic.plays.PlayReportTarget
import java.io.File

/** Play reports through fork-subsonic's queue, which loses none offline and counts none twice. [show] is null when the server can't show what plays. */
internal class QueuedPlays(
    private val source: MusicSource,
    file: File,
    target: PlayReportTarget,
    private val show: (suspend (String) -> Unit)? = null,
) : PlayReports {
    private val queue = PlayReportQueue(FilePlayReportStore(file), target)

    override val showsPlaying: Boolean get() = show != null

    override suspend fun playing(song: SourceKey) {
        show?.invoke(source.itemOf(song, ItemKind.Song))
    }

    override suspend fun played(song: SourceKey, startedAtMs: Long) {
        queue.add(source.itemOf(song, ItemKind.Song), startedAtMs)
        queue.flush()
    }

    override suspend fun flush(): Int {
        queue.flush()
        return queue.waiting()
    }
}

/** For servers other than Subsonic ones: says their failures in the words the queue decides by. */
internal class PlayTarget(
    override val account: String,
    private val send: suspend (song: String, startedAtMs: Long) -> Unit,
    /** When the server last counted a play of a song. */
    private val lastPlayedMs: suspend (song: String) -> Long?,
) : PlayReportTarget {
    override suspend fun report(play: PlayReport) = translated { send(play.songId, play.startedAtMs) }

    /** A later play can hide this one, which then counts as arrived: one missing is better than one counted twice. */
    override suspend fun hasCounted(play: PlayReport): Boolean =
        translated { (lastPlayedMs(play.songId) ?: 0) > play.startedAtMs - ONE_SECOND }

    private inline fun <T> translated(action: () -> T): T = try {
        action()
    } catch (e: SourceException) {
        val message = e.message.orEmpty()
        throw when (e.problem) {
            Problem.NotFound -> SubsonicException.NotFound(message)
            Problem.Login -> SubsonicException.WrongLogin(message)
            Problem.Unreachable -> SubsonicException.ConnectionFailed(e.detail)
            else -> SubsonicException.Refused(0, message)
        }
    }

    private companion object {
        const val ONE_SECOND = 1_000 // servers may drop the milliseconds
    }
}
