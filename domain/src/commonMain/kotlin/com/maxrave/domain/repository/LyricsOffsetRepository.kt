package com.maxrave.domain.repository

import com.maxrave.domain.data.model.lyrics.LyricsOffset
import com.maxrave.domain.data.model.lyrics.LyricsOffsetTarget
import kotlinx.coroutines.flow.Flow

/** The lyrics timing offsets: one for all songs, one per song and one per headphones or speaker. They add up. */
interface LyricsOffsetRepository {
    /** What a lyrics display subtracts from the player's position. */
    val totalMs: Flow<Int>

    /** The offsets the user can change now: for all songs first, then the song playing, then the device in use. */
    val offsets: Flow<List<LyricsOffset>>

    /** 0 removes the offset. */
    suspend fun set(
        target: LyricsOffsetTarget,
        offsetMs: Int,
    )
}
