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
package com.maxrave.common.fork

import com.maxrave.common.MERGING_DATA_TYPE

/**
 * Songs from the user's own music (fork-sources) sit in the queue and the database beside YouTube's,
 * with a key such as `own:song:<source>:<item>` where a video id would be. No YouTube id has a colon.
 */
private const val OWN_SONG = "own:song:"
private const val OWN_STATION = "own:radio:"

private val OWN_KEY =
    Regex("own(:|%3A|%253A)(song|album|artist|playlist|genre|cover|radio)(:|%3A|%253A)", RegexOption.IGNORE_CASE)

/** Whether [id] is one of the user's own songs and not a YouTube video. */
fun isOwnSong(id: String?): Boolean =
    id != null && id.removePrefix(MERGING_DATA_TYPE.VIDEO).let { it.startsWith(OWN_SONG) || it.startsWith(OWN_STATION) }

/** An internet radio station of the user's server. It has no end, so nothing may cache, measure, fade or count it. */
fun isOwnStation(id: String?): Boolean = id != null && id.startsWith(OWN_STATION)

/** Whether a web address or a message names anything of the user's own, however it is encoded. */
fun holdsOwnKey(text: String): Boolean = OWN_KEY.containsMatchIn(text)

/** [id] for a service that knows YouTube ids only: null for the user's own songs. */
fun youTubeIdOrNull(id: String?): String? = id?.takeUnless(::isOwnSong)
