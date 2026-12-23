/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
