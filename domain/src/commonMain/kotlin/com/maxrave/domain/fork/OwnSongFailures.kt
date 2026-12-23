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
package com.maxrave.domain.fork

import com.maxrave.common.MERGING_DATA_TYPE
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock

/** Why one of the user's own songs didn't play. */
sealed interface OwnSongFailure {
    /** The source gave no song: server off, login gone, file moved. [message] can be shown as it is. */
    data class NoAnswer(
        val message: String,
    ) : OwnSongFailure

    /** The file is there, but this device can't play it. */
    data object Undecodable : OwnSongFailure
}

/** Carries the reason from where a song's bytes are opened to where the user is told. */
class OwnSongFailureMemory(
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private data class State(
        val reasons: Map<String, String> = emptyMap(),
        val told: Pair<String, Long>? = null,
    )

    private val state = MutableStateFlow(State())

    fun noAnswer(
        songId: String,
        message: String,
    ) = state.update { it.copy(reasons = (if (it.reasons.size >= MAX_SONGS) emptyMap() else it.reasons) + (songId.plain() to message)) }

    /** The song's bytes came after all. */
    fun answered(songId: String) = state.update { it.copy(reasons = it.reasons - songId.plain()) }

    /**
     * What to tell the user now that the player gave up on [songId]. Without a reason from the source the
     * file itself is at fault. Null when they were told a moment ago: players report one failure twice.
     */
    fun toTell(songId: String): OwnSongFailure? {
        val id = songId.plain()
        val now = nowMs()
        val before = state.value
        if (before.told?.let { (last, at) -> last == id && now - at < REPEAT_MS } == true) return null
        state.update { it.copy(reasons = it.reasons - id, told = id to now) }
        return before.reasons[id]?.let(OwnSongFailure::NoAnswer) ?: OwnSongFailure.Undecodable
    }

    private fun String.plain() = removePrefix(MERGING_DATA_TYPE.VIDEO)

    private companion object {
        const val REPEAT_MS = 2_000L
        const val MAX_SONGS = 50
    }
}

val OwnSongFailures = OwnSongFailureMemory()
