/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork.own

import com.maxrave.domain.data.model.library.LibraryCollectionPreview
import com.maxrave.domain.fork.OwnOnDevice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** The downloaded songs' card with the kept own songs, which its list shows too. At most [covers] covers. */
internal fun Flow<LibraryCollectionPreview>.withKept(
    device: OwnOnDevice?,
    covers: Int,
): Flow<LibraryCollectionPreview> =
    if (device == null) {
        this
    } else {
        combine(this, device.kept) { downloaded, kept ->
            LibraryCollectionPreview(
                count = downloaded.count + kept.size,
                thumbnails = (downloaded.thumbnails + kept.mapNotNull { it.thumbnails }).take(covers),
            )
        }
    }
