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
