/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Canvas addresses that would not play. Each is passed over for a while and then tried again, so that a short
 * network fault does not cost a song its canvas. Nothing is kept once the app closes.
 */
@OptIn(ExperimentalTime::class)
object FailedClips {
    const val KEEP_MS = 10 * 60_000L

    /** Address to the time it failed. */
    private val failed = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val _news = MutableSharedFlow<String>(extraBufferCapacity = 16)

    /** Addresses that just failed. One that several players report comes once. */
    val news: Flow<String> = _news

    fun report(
        url: String,
        nowMs: Long = now(),
    ) {
        val before = failed.getAndUpdate { old -> old.filterValues { nowMs - it in 0..<KEEP_MS } + (url to nowMs) }
        if (!before.isFailed(url, nowMs)) _news.tryEmit(url)
    }

    fun has(
        url: String?,
        nowMs: Long = now(),
    ): Boolean = url != null && failed.value.isFailed(url, nowMs)

    fun clear() {
        failed.value = emptyMap()
    }

    private fun Map<String, Long>.isFailed(
        url: String,
        nowMs: Long,
    ): Boolean = this[url]?.let { nowMs - it in 0..<KEEP_MS } == true

    private fun now() = Clock.System.now().toEpochMilliseconds()
}
