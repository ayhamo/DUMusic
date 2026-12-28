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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What crossfade was before Automix: "on" or "off", and its length in ms. */
private const val CROSSFADE_BEFORE = "fork_crossfade_before_automix"
private const val ON = "on"
private const val OFF = "off"

/** Two quick taps are done one after the other. */
private val switching = Mutex()

/** Whether songs are mixed by Automix now: it takes the place of the crossfade whose length is Auto. */
val DataStoreManager.automixOn: Flow<Boolean>
    get() =
        combine(crossfadeEnabled, crossfadeDuration, automixV2) { crossfade, duration, automix ->
            crossfade == DataStoreManager.TRUE && duration == DataStoreManager.CROSSFADE_DURATION_AUTO && automix
        }.distinctUntilChanged()

/** One switch for all it needs. Off brings back the crossfade that was there before, or none when that isn't known. */
suspend fun DataStoreManager.setAutomixOn(on: Boolean) =
    switching.withLock {
        if (on == automixOn.first()) return@withLock
        if (on) {
            rememberCrossfade()
            setAutomixV2(true)
            setCrossfadeDuration(DataStoreManager.CROSSFADE_DURATION_AUTO)
            setCrossfadeEnabled(true)
        } else {
            val before = getString(CROSSFADE_BEFORE).first().orEmpty().split(':')
            setAutomixV2(false)
            before.getOrNull(1)?.toIntOrNull()?.let { setCrossfadeDuration(it) }
            setCrossfadeEnabled(before.first() == ON)
        }
    }

/** Before the user changes crossfade by hand: choosing Auto as its length can switch Automix on too. */
suspend fun DataStoreManager.rememberCrossfade() {
    if (automixOn.first()) return
    val state = if (crossfadeEnabled.first() == DataStoreManager.TRUE) ON else OFF
    putString(CROSSFADE_BEFORE, "$state:${crossfadeDuration.first()}")
}
