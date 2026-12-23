package org.simpmusic.fork.ownmusic

import com.maxrave.domain.fork.OwnMusicLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.Sources
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey

/** The app's questions and news about own songs, each to the source the song is from. */
internal class OwnLink(
    private val sources: Sources,
    private val hearts: OwnHearts,
    networkBack: Flow<Unit>,
    private val scope: CoroutineScope,
) : OwnMusicLink {
    private val outbox = OwnOutbox(scope, networkBack) { hearts.flush() + flushPlays() }

    override fun start() = outbox.nudge()

    override suspend fun heart(song: String): Boolean? = key(song)?.let { hearts.of(it) }

    override suspend fun setHeart(song: String, liked: Boolean) {
        hearts.set(key(song) ?: return, liked)
        outbox.nudge()
    }

    override fun playing(song: String) {
        val key = key(song) ?: return
        scope.launch {
            quietly { sources.of(key)?.plays?.takeIf { it.showsPlaying }?.playing(key) }
        }
    }

    override fun heard(song: String, startedAtMs: Long) {
        val key = key(song) ?: return
        scope.launch {
            quietly { sources.of(key)?.plays?.played(key, startedAtMs) }
            outbox.nudge()
        }
    }

    private suspend fun flushPlays(): Int = sources.all().sumOf { added -> quietly { added.source?.plays?.flush() } ?: 0 }

    private fun key(song: String) = SourceKey.parse(song)?.takeIf { it.kind == ItemKind.Song }
}

/** Null instead of a source's failure, for what the user didn't ask for just now. */
internal suspend fun <T> quietly(action: suspend () -> T): T? = try {
    action()
} catch (_: SourceException) {
    null
}
