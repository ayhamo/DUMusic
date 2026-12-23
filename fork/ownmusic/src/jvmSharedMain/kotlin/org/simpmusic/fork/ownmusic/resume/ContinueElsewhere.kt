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
package org.simpmusic.fork.ownmusic.resume

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.simpmusic.fork.ownmusic.toTrack
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.SavedPlace
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Moves the queue between the user's devices through the queue their server keeps.
 *
 * It saves only while and right after something plays here, so an idle device never replaces what another
 * one saved. What another one saved is only offered; the user decides.
 */
class ContinueElsewhere internal constructor(
    private val player: Lazy<QueuePlayer>,
    private val isOn: Flow<Boolean>,
    private val isOffline: () -> Boolean,
    private val memory: ContinueMemory,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    private val pause: suspend (Long) -> Unit = { delay(it) },
    private val sources: suspend () -> List<MusicSource>,
) {
    private val started = AtomicBoolean()
    private val offered = MutableStateFlow<SavedPlace?>(null)

    @Volatile
    private var isPlaying = false
    private var lookedAt = Long.MIN_VALUE
    private var failures = 0
    private var nextTryAt = 0L

    /** What another device was playing, while the user is asked about it. */
    val offer: StateFlow<SavedPlace?> = offered.asStateFlow()

    /** From when there is a player. Does it once, and nothing at all until the user turns it on. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            isOn.collectLatest { on ->
                if (on) follow() else offered.value = null
            }
        }
    }

    private suspend fun follow() {
        var playedHere = false
        player.value.moments.collectLatest { moment ->
            isPlaying = moment.isPlaying
            if (moment.isPlaying) {
                playedHere = true
                offered.value = null
                while (true) {
                    pause(if (failures == 0) SETTLE_MS else EVERY_MS)
                    if (now() >= nextTryAt) save()
                    pause(EVERY_MS)
                }
            } else if (playedHere) {
                pause(PAUSE_MS) // between two songs it looks like a pause
                // Only shortly: later the other device may have saved something newer.
                for (wait in PAUSE_TRIES_MS) {
                    pause(wait)
                    if (save()) break
                }
                playedHere = false
            }
        }
    }

    /** True when there is nothing left to do. */
    private suspend fun save(): Boolean {
        if (isOffline()) return true
        val servers = sources().filter { it.queue != null }.associateBy { it.info.id }
        val part = player.value.now().partFor(servers.keys) ?: return true
        return try {
            servers.getValue(part.source).queue!!.save(part.songs, part.current, part.positionMs)
            withContext(Dispatchers.IO) { memory.saved(part) }
            failures = 0
            true
        } catch (_: SourceException) {
            nextTryAt = now() + (EVERY_MS shl failures.coerceAtMost(5))
            failures++
            false
        }
    }

    /** Looks for something newer from another device. For when the app comes to the front. */
    suspend fun look() {
        if (!isOn.first() || isOffline() || isPlaying || offered.value != null) return
        if (lookedAt != Long.MIN_VALUE && now() - lookedAt < LOOK_AGAIN_MS) return
        lookedAt = now()
        val found = sources().mapNotNull { source ->
            try {
                source.queue?.read()
            } catch (_: SourceException) {
                null
            }
        }
        val newest = found.filter(::isWorthAsking).maxByOrNull { it.savedAtMs ?: 0 }
        if (!isPlaying) offered.value = newest
    }

    private fun isWorthAsking(place: SavedPlace): Boolean {
        if (place.songs.isEmpty()) return false
        val savedAt = place.savedAtMs ?: return false
        return now() - savedAt < TOO_OLD_MS && !memory.isOurs(place) && !memory.isRefused(place, now())
    }

    fun accept() {
        val place = offered.value ?: return
        offered.value = null
        scope.launch { player.value.replace(place.songs.map { it.toTrack() }, place.index, place.positionMs) }
    }

    fun refuse() {
        val place = offered.value ?: return
        offered.value = null
        scope.launch(Dispatchers.IO) { memory.refuse(place, now()) }
    }

    internal companion object {
        const val SETTLE_MS = 3_000L
        const val EVERY_MS = 30_000L
        const val PAUSE_MS = 500L
        val PAUSE_TRIES_MS = listOf(0L, 5_000L, 20_000L)
        const val LOOK_AGAIN_MS = 60_000L
        const val TOO_OLD_MS = 7L * 24 * 60 * 60 * 1000
    }
}
