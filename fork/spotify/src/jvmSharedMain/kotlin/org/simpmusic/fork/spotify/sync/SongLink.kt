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
package org.simpmusic.fork.spotify.sync

import kotlinx.serialization.Serializable
import org.simpmusic.fork.spotify.MINUTE_MS

/** One song on both services, and what the sync last knew of it on each. */
@Serializable
internal data class SongLink(
    val uri: String,
    val videoId: String,
    /** The song's keys on both sides, to recognise it when a service files it under another id. */
    val keys: Set<String>,
    val spotify: Known,
    val youtube: Known,
    /** Spotify's time of the like, to notice a song liked again. */
    val spotifyAddedAtMs: Long = 0,
    /** The lengths, to tell songs of the same name apart. 0 when not known. */
    val spotifyMs: Long = 0,
    val youtubeMs: Long = 0,
) {
    fun on(side: Side): Known = if (side == Side.Spotify) spotify else youtube

    fun with(side: Side, known: Known) = if (side == Side.Spotify) copy(spotify = known) else copy(youtube = known)

    fun id(side: Side): String = if (side == Side.Spotify) uri else videoId

    fun lengthMs(side: Side): Long =
        if (side == Side.Spotify) spotifyMs.takeIf { it > 0 } ?: youtubeMs else youtubeMs.takeIf { it > 0 } ?: spotifyMs

    fun withLength(side: Side, ms: Long) = if (ms <= 0) this else if (side == Side.Spotify) copy(spotifyMs = ms) else copy(youtubeMs = ms)
}

@Serializable
enum class Side {
    Spotify,
    YouTube,
    ;

    val other: Side get() = if (this == Spotify) YouTube else Spotify
}

/** [atMs] is when the sync itself last changed it, 0 for what the user did. */
@Serializable
internal data class Known(
    val state: State,
    val atMs: Long = 0,
    /** When a run first missed it in the list, 0 while it is there. One look isn't enough to take it away elsewhere. */
    val missingSinceMs: Long = 0,
    /** How often adding it was begun without success. */
    val tries: Int = 0,
) {
    enum class State {
        /** Seen in the service's list. */
        Here,

        /** About to be added. Saved before the request, so an interruption is noticed. */
        Adding,

        /** Added by the sync, not seen in the list yet. */
        Added,

        /** Taken away by the user, or never kept by the service. */
        Gone,

        /** Taken away by the sync. */
        Removed,
    }

    /** What a complete listing says now, held against what was known. */
    fun seen(listed: Boolean, nowMs: Long): Seen {
        val recent = nowMs - atMs < SETTLING_MS
        return when (state) {
            State.Here -> if (listed) Seen.Present else if (recent) Seen.TooEarly else Seen.TakenAway
            State.Adding -> if (listed) Seen.Present else if (recent) Seen.TooEarly else Seen.NotAdded
            State.Added -> if (listed) Seen.Present else if (recent) Seen.TooEarly else Seen.Absent
            State.Gone -> if (listed) Seen.Back else Seen.Absent
            State.Removed -> if (recent) Seen.TooEarly else if (listed) Seen.Back else Seen.Absent
        }
    }

    companion object {
        /** YouTube Music takes a while to list a change, so the sync's own changes prove nothing for this long. */
        const val SETTLING_MS = 30 * MINUTE_MS

        /** A song the service refused this often isn't sent again. */
        const val MOST_TRIES = 3
    }
}

internal enum class Seen {
    Present,

    /** Listed again after it was gone: the user's own new choice. */
    Back,

    /** The sync changed it a moment ago; the list may be old. */
    TooEarly,

    /** It was in the list and isn't any more. */
    TakenAway,

    /** The sync was interrupted before or while adding it. */
    NotAdded,
    Absent,
    ;

    val listed: Boolean get() = this == Present || this == Back
}
