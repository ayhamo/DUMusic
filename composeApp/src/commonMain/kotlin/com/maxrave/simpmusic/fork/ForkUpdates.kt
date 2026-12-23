/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.fork.ForkPrefs
import com.maxrave.simpmusic.ui.component.SettingItem
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatform
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.auto_check_for_update
import simpmusic.composeapp.generated.resources.check_for_update
import simpmusic.composeapp.generated.resources.checking
import simpmusic.composeapp.generated.resources.fork_update_auto_description
import simpmusic.composeapp.generated.resources.fork_update_downloading
import simpmusic.composeapp.generated.resources.fork_update_failed
import simpmusic.composeapp.generated.resources.fork_update_idle
import simpmusic.composeapp.generated.resources.fork_update_newest
import simpmusic.composeapp.generated.resources.fork_update_ready

/** SimpMusic's own update check offers SimpMusic's releases, which are not ours. */
const val OFFERS_SIMPMUSIC_RELEASES = false

/** The popups in which SimpMusic's developer speaks to the user: their blog, a review, a star for another project. */
const val SHOWS_SIMPMUSIC_MESSAGES = false

/** Our updates. Only the portable PC app has one, and only once the build knows where our releases are. */
interface ForkUpdater {
    val state: StateFlow<ForkUpdateState>

    /** Looks for a newer version and downloads it. It is put in place at the next start. */
    fun check()
}

sealed interface ForkUpdateState {
    data object Idle : ForkUpdateState

    data object Checking : ForkUpdateState

    data object Newest : ForkUpdateState

    data class Downloading(
        val version: String,
        val percent: Int,
    ) : ForkUpdateState

    data class Ready(
        val version: String,
    ) : ForkUpdateState

    data object Failed : ForkUpdateState
}

/** Two rows in Settings > About, where there is an updater. */
@Composable
fun ForkUpdateItems() {
    val updater = remember { KoinPlatform.getKoin().getOrNull<ForkUpdater>() } ?: return
    val state by updater.state.collectAsStateWithLifecycle()
    ForkSwitchItem(
        key = ForkPrefs.AUTO_UPDATE,
        title = stringResource(Res.string.auto_check_for_update),
        subtitle = stringResource(Res.string.fork_update_auto_description),
    )
    SettingItem(
        title = stringResource(Res.string.check_for_update),
        subtitle = state.text(),
        onClick = updater::check,
    )
}

@Composable
private fun ForkUpdateState.text(): String =
    when (this) {
        ForkUpdateState.Idle -> stringResource(Res.string.fork_update_idle)
        ForkUpdateState.Checking -> stringResource(Res.string.checking)
        ForkUpdateState.Newest -> stringResource(Res.string.fork_update_newest)
        is ForkUpdateState.Downloading -> stringResource(Res.string.fork_update_downloading, version, "$percent%")
        is ForkUpdateState.Ready -> stringResource(Res.string.fork_update_ready, version)
        ForkUpdateState.Failed -> stringResource(Res.string.fork_update_failed)
    }
