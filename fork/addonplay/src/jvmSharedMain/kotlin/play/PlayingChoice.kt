/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay.play

import com.maxrave.domain.fork.addons.AddonPlayback
import com.maxrave.domain.fork.addons.PlayingQuality
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import org.simpmusic.fork.addonplay.store.AddonBook

/** The player menu's side: what the user picks for the playing song. */
internal class PlayingChoice(private val book: AddonBook, scope: CoroutineScope) : AddonPlayback {
    private class Attached(val follower: AddonFollower, val player: AddonPlayer)

    private val attached = MutableStateFlow<Attached?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    override val quality: StateFlow<PlayingQuality?> =
        attached.flatMapLatest { it?.follower?.quality ?: flowOf(null) }.stateIn(scope, SharingStarted.Eagerly, null)

    fun follow(follower: AddonFollower, player: AddonPlayer) {
        attached.value = Attached(follower, player)
    }

    override suspend fun choice(videoId: String): String? = book.choice(videoId)

    override suspend fun upgrade() {
        val now = attached.value ?: return
        val song = now.playing() ?: return
        if (book.choice(song.id) == AddonBook.YOUTUBE) book.setChoice(song.id, null)
        now.follower.again(song)
    }

    override suspend fun choose(source: String?) {
        val now = attached.value ?: return
        val song = now.playing() ?: return
        book.setChoice(song.id, source)
        if (source == AddonBook.YOUTUBE) now.follower.leave(song.id) else now.follower.again(song)
    }

    /** The song the menu is about, also while it is paused. */
    private suspend fun Attached.playing() = (player.now()?.track ?: follower.shownTrack)?.takeIf { it.usable }?.song
}
