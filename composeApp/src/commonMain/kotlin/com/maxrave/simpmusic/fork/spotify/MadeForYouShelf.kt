/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.spotify

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.maxrave.simpmusic.Platform
import com.maxrave.simpmusic.expect.ui.HorizontalScrollBar
import com.maxrave.simpmusic.extension.mouseDragScroll
import com.maxrave.simpmusic.getPlatform
import com.maxrave.simpmusic.ui.theme.typo
import kotlin.time.AbstractLongTimeSource
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.spotifyapp.SpotifyListInfo
import org.simpmusic.fork.spotifyapp.SpotifyLists
import org.simpmusic.fork.spotifyapp.SpotifyOptions
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.spotify_made_for_you
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** The time of day. Android's own monotonic clock stands still while the phone sleeps. */
private object WallClock : AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
    override fun read(): Long = Clock.System.now().toEpochMilliseconds()
}

/**
 * Asks once per visit of the app, and again when it is switched on. A failure only leaves the shelf out until the user
 * comes back to it.
 */
class MadeForYouViewModel(
    options: SpotifyOptions,
    lists: SpotifyLists?,
    clock: TimeSource = WallClock,
) : ViewModel() {
    private val tries = MutableStateFlow(0)

    /** Set while the last answer was a failure. */
    private var failedAt: TimeMark? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    val mixes: StateFlow<List<SpotifyListInfo>> =
        (if (lists == null) flowOf(false) else options.mixes)
            .combine(tries) { on, _ -> on }
            .transformLatest { on ->
                failedAt = null
                emit(emptyList())
                if (on && lists != null) {
                    when (val loaded = load { lists.mixes() }) {
                        is Loaded.Here -> {
                            emit(loaded.value)
                        }

                        else -> {
                            failedAt = clock.markNow()
                        }
                    }
                }
            }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** Asks again after a failure, at most once a minute: the shelf also calls this each time it is scrolled into sight. */
    fun retryFailed() {
        val failed = failedAt ?: return
        if (failed.elapsedNow() in Duration.ZERO..<1.minutes) return // less than zero: the clock was set back
        failedAt = null
        tries.value++
    }
}

/** Home's shelf of what Spotify makes for the user. Nothing while it is off, empty or not loaded. */
@Composable
fun MadeForYouShelf(
    navController: NavController,
    side: Dp = 15.dp,
    viewModel: MadeForYouViewModel = koinViewModel(),
) {
    val mixes by viewModel.mixes.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.retryFailed() }
    if (mixes.isEmpty()) return
    val state = rememberLazyListState()
    Column(Modifier.padding(horizontal = side)) {
        Text(
            text = stringResource(Res.string.spotify_made_for_you),
            style = typo().headlineMedium,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        )
        LazyRow(modifier = Modifier.mouseDragScroll(state), state = state) {
            items(mixes, key = { it.id }) { SpotifyCard(it, navController) }
        }
        if (getPlatform() == Platform.Desktop) HorizontalScrollBar(Modifier.fillMaxWidth().padding(horizontal = 16.dp), state)
    }
}
