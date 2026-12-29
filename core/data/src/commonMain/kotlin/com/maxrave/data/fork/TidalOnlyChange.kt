/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.entities.NewFormatEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Leaves out a row that only got Tidal's tempo and key: that is no new play to report. */
internal fun Flow<NewFormatEntity?>.withoutTidalOnlyChanges(): Flow<NewFormatEntity?> =
    distinctUntilChanged { old, new -> old != null && new != null && old.withoutTidal() == new.withoutTidal() }

private fun NewFormatEntity.withoutTidal() = copy(bpm = null, musicKey = null, keyScale = null)
