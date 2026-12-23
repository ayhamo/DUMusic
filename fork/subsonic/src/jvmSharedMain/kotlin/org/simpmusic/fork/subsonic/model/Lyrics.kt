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
package org.simpmusic.fork.subsonic.model

import kotlinx.serialization.Serializable
import org.simpmusic.fork.subsonic.json.BlankAsNull
import org.simpmusic.fork.subsonic.json.RowsSerializer

// `getLyricsBySongId` as it is sent; callers get [org.simpmusic.fork.subsonic.lyrics.SongLyrics].

@Serializable
internal data class LyricsRows(@Serializable(RowsSerializer::class) val structuredLyrics: List<LyricsRow> = emptyList())

@Serializable
internal data class LyricsRow(
    @Serializable(BlankAsNull::class) val kind: String? = null,
    @Serializable(BlankAsNull::class) val lang: String? = null,
    val synced: Boolean = false,
    val offset: Long = 0,
    @Serializable(RowsSerializer::class) val line: List<LineRow> = emptyList(),
    @Serializable(RowsSerializer::class) val cueLine: List<CueLineRow> = emptyList(),
    @Serializable(RowsSerializer::class) val agents: List<AgentRow> = emptyList(),
)

@Serializable
internal data class LineRow(val start: Long? = null, val end: Long? = null, val value: String = "")

/** Word timing for the line at [index]. */
@Serializable
internal data class CueLineRow(
    val index: Int,
    val end: Long? = null,
    val value: String = "",
    val agentId: String? = null,
    @Serializable(RowsSerializer::class) val cue: List<CueRow> = emptyList(),
)

/** [byteStart] and [byteEnd] count UTF-8 bytes in the cue line's text; both are part of the word. */
@Serializable
internal data class CueRow(
    val start: Long,
    val end: Long? = null,
    val byteStart: Int = -1,
    val byteEnd: Int = -1,
    val value: String = "",
)

@Serializable
internal data class AgentRow(
    val id: String,
    @Serializable(BlankAsNull::class) val role: String? = null,
    @Serializable(BlankAsNull::class) val name: String? = null,
)
