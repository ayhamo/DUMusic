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
package org.simpmusic.fork.ownmusic

import com.maxrave.domain.fork.OwnLyrics
import com.maxrave.domain.fork.OwnLyricsLine
import com.maxrave.domain.fork.OwnMusicLink
import com.maxrave.domain.fork.OwnRadioPart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.simpmusic.fork.sources.Sources
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Lyrics
import org.simpmusic.fork.sources.model.SourceKey
import java.io.IOException

/** The app's questions and news about own songs, each to the source the song is from. */
internal class OwnLink(
    private val sources: Sources,
    private val hearts: OwnHearts,
    private val mixes: OwnMixes,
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

    override suspend fun lyrics(song: String): OwnLyrics? =
        key(song)?.let { key -> quietly { sources.of(key)?.lyrics?.lyrics(key) } }?.toOwnLyrics()

    override suspend fun startRadio(song: String): OwnRadioPart? = key(song)?.let { quietly { mixes.start(it) } }?.toPart()

    override suspend fun playOn(song: String): OwnRadioPart? = key(song)?.let { quietly { mixes.playOn(it) } }?.toPart()

    override suspend fun moreRadio(song: String, next: String): OwnRadioPart? {
        val from = key(next) ?: return null
        return quietly { mixes.more(song, from) }?.toPart()
    }

    private fun MixPart.toPart() = OwnRadioPart(songs.map { it.toTrack() }, next.toString())

    /** One that fails still has something to send, as far as anyone knows. */
    private suspend fun flushPlays(): Int = sources.all().sumOf { added -> quietly { added.source?.plays?.flush() ?: 0 } ?: 1 }

    private fun key(song: String) = SourceKey.parse(song)?.takeIf { it.kind == ItemKind.Song }
}

internal fun Lyrics.toOwnLyrics() =
    OwnLyrics(lines.map { line -> OwnLyricsLine(line.startMs, line.endMs, line.text, line.words.map { it.startMs to it.text }) }, synced)

/** Null instead of a failure of the source or of this device's storage, for what the user didn't ask for just now. */
internal suspend fun <T> quietly(action: suspend () -> T): T? = try {
    action()
} catch (_: IOException) { // a SourceException is one
    null
}
