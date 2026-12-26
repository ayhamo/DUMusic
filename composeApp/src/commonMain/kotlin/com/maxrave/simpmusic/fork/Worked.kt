/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import com.maxrave.domain.utils.LocalResource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.lastOrNull

/** Whether a change to a playlist worked everywhere: here comes first, YouTube after it, and each says how it went. */
internal suspend fun Flow<LocalResource<String>>.worked(): Boolean = lastOrNull() is LocalResource.Success
