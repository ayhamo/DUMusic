/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.Sources
import org.simpmusic.fork.sources.model.FileFacts
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong
import java.util.Locale

/** What the source called [source] says of a song right now. */
data class OwnSongInfo(
    val song: SourceSong? = null,
    val source: String = "",
    val canRate: Boolean = false,
    val problem: String? = null,
)

suspend fun Sources.info(song: SourceKey): OwnSongInfo {
    val source = here(song)
    return OwnSongInfo(source.song(song), source.info.name, canRate = source.ratings != null)
}

/** [stars] from 1 to 5; 0 takes the rating away. */
suspend fun Sources.rate(
    song: SourceKey,
    stars: Int,
) = here(song).ratings?.set(song, stars) ?: throw gone()

private suspend fun Sources.here(song: SourceKey): MusicSource = of(song) ?: throw gone()

private fun gone() = SourceException(Problem.Login, "This source was removed, or needs you to sign in again")

/** `FLAC · 24 bit · 96 kHz · 2900 kbit/s · 81.4 MB` */
fun FileFacts.inWords(): String =
    listOfNotNull(
        extension?.uppercase(Locale.ROOT),
        bitDepth?.takeIf { it > 0 }?.let { "$it bit" },
        sampleRate?.takeIf { it > 0 }?.let { "${(it / 1000.0).toString().removeSuffix(".0")} kHz" },
        bitRate?.takeIf { it > 0 }?.let { "$it kbit/s" },
        sizeBytes?.takeIf { it > 0 }?.let { "%.1f MB".format(Locale.ROOT, it / 1_000_000.0) },
    ).joinToString(" · ")
