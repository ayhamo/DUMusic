/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.common.SponsorBlockType
import com.maxrave.domain.manager.DataStoreManager.Values.TRUE

/** Whether SponsorBlock skips parts of this type, from what is [stored] for it: nobody chose yet, then only the non-music part. */
internal fun SponsorBlockType.isSkipped(stored: String?): Boolean = if (stored == null) this == SponsorBlockType.MUSIC_OFF_TOPIC else stored == TRUE
