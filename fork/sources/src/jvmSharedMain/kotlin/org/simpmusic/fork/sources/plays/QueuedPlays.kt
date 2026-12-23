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
