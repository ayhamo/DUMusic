/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.simpmusic.server.http.ForkEventDto
import com.maxrave.simpmusic.server.http.ServerEvent
import com.maxrave.simpmusic.server.route.changes
import kotlinx.coroutines.flow.Flow

/** Tells the app to read [part] again whenever this flow has something new. */
internal fun Flow<Any?>.tells(part: String): Flow<ServerEvent> = changes(ForkEventDto(part))
