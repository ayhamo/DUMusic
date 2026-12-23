package com.maxrave.domain.data.model.lyrics

import com.maxrave.domain.data.player.OutputRef

/** What a lyrics offset belongs to. A change names its target, so a song or device that changes meanwhile cannot redirect it. */
sealed interface LyricsOffsetTarget {
    data object AllSongs : LyricsOffsetTarget

    data class Song(
        val videoId: String,
    ) : LyricsOffsetTarget

    data class Output(
        val output: OutputRef,
    ) : LyricsOffsetTarget
}

/** One offset that applies right now, in milliseconds. Positive shows the lyrics later. */
data class LyricsOffset(
    val target: LyricsOffsetTarget,
    val offsetMs: Int,
)
