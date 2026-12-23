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
