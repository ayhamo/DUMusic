/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

data class HistoryPage(
    val state: HistoryState = HistoryState(),
    val unmatched: List<UnmatchedSong> = emptyList(),
)

/**
 * What the page of the listening history shows while it is open. After each of [corrected] everything is read again.
 * [before] are the unmatched songs to show until they are read.
 */
fun SpotifyHistory.page(corrected: Flow<Unit>, before: List<UnmatchedSong> = emptyList()): Flow<HistoryPage> = channelFlow {
    val songs = MutableStateFlow(before)
    val changed = state.map { it.imports to it.songsToFind }.distinctUntilChanged()
    launch { merge(changed, corrected).collect { ifItWorks { songs.value = unmatched() } } }
    launch { corrected.collect { ifItWorks(::refresh) } }
    launch {
        // Songs are looked up in the background, a few hundred at a time.
        while (true) {
            ifItWorks(::refresh)
            delay(5_000)
        }
    }
    combine(state, songs, ::HistoryPage).collect(::send)
}

private suspend fun ifItWorks(read: suspend () -> Unit) {
    try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // The page keeps what it has until the next time.
    }
}
