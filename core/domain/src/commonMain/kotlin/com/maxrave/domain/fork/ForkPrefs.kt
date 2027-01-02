/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** SimpMusic's own update check offers SimpMusic's releases, which are not ours. */
const val OFFERS_SIMPMUSIC_RELEASES = false

/** Our switches, stored beside SimpMusic's settings. All but [ON_BY_DEFAULT] are off until the user turns them on. */
object ForkPrefs {
    /** PC: 5.1 and 7.1 go to the system as they are, Dolby and DTS untouched. */
    const val SURROUND_PASSTHROUGH = "fork_surround_passthrough"

    /** Next and Previous blend like the end of a song does, while crossfade is on. */
    const val CROSSFADE_ON_SKIP = "fork_crossfade_on_skip"

    /** Portable PC app: look for a new version at every start. */
    const val AUTO_UPDATE = "fork_auto_update"

    /** Songs of the user's own that YouTube has too count in its history. */
    const val OWN_IN_YOUTUBE_HISTORY = "fork_own_in_youtube_history"

    /** Not a switch: artist logos and videos stored before their artist was checked are gone. */
    const val ARTIST_ARTWORK_CHECKED = "fork_artist_artwork_checked"
}

private val ON_BY_DEFAULT = setOf(ForkPrefs.AUTO_UPDATE)

/** Whether switch [key] is on, given what is [saved] for it: null until the user has touched it. */
internal fun isForkSwitchOn(
    key: String,
    saved: String?,
): Boolean = if (key in ON_BY_DEFAULT) saved != DataStoreManager.FALSE else saved == DataStoreManager.TRUE

fun DataStoreManager.forkSwitch(key: String): Flow<Boolean> = getString(key).map { isForkSwitchOn(key, it) }.distinctUntilChanged()

suspend fun DataStoreManager.setForkSwitch(
    key: String,
    on: Boolean,
) = putString(key, if (on) DataStoreManager.TRUE else DataStoreManager.FALSE)
