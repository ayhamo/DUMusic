/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.utils.trackMatchScore
import org.simpmusic.lyrics.FoundLyrics
import kotlin.math.abs

/**
 * The ISRC these lyrics are filed under, if they are surely for this recording. Lyrics may come from a close
 * relative ("Song (Taylor's Version)" for "Song"), whose words fit but whose recording is another one.
 */
internal fun FoundLyrics.isrcOf(
    title: String,
    durationSeconds: Int?,
): String? {
    val length = this.durationSeconds?.takeIf { it > 0 } ?: return null
    val wanted = durationSeconds?.takeIf { it > 0 } ?: return null
    return isrc?.takeIf { abs(length - wanted) <= MAX_APART_SECONDS && trackMatchScore(title, emptyList(), this.title, emptyList()) == 1f }
}

private const val MAX_APART_SECONDS = 3
