/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic.kept

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

enum class Link { None, Metered, Free }

/** What this device is connected with. */
fun interface Connection {
    fun link(): Flow<Link>
}

/** Null while kept music may be fetched, else what stands in the way. */
internal fun keptGate(link: Flow<Link>, onMobile: Flow<Boolean>, offlineMode: Flow<Boolean>): Flow<KeptWait?> =
    combine(link, onMobile, offlineMode) { now, mobileAllowed, offline ->
        when {
            offline -> KeptWait.OfflineMode
            now == Link.None -> KeptWait.Network
            now == Link.Metered && !mobileAllowed -> KeptWait.Wifi
            else -> null
        }
    }
