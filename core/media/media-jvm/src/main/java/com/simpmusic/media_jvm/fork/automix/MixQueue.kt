/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import com.maxrave.logger.Logger
import kotlin.coroutines.cancellation.CancellationException

/** Where [item] is now, which was at [index]: the queue may have been edited since. -1 when it is gone. */
internal fun <T : Any> List<T>.placeOf(item: T, index: Int, same: (T, T) -> Boolean): Int {
    val at = indexOfFirst { it === item }
    return if (at < 0 && getOrNull(index)?.let { same(it, item) } == true) index else at
}

/** What [load] finds, or null when it fails: an exception would end the mix, or close the app. */
internal suspend fun <T : Any> orNull(load: suspend () -> T?): T? =
    try {
        load()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.w("Automix", "The next song's link failed: $e")
        null
    }

/** A song's length in ms on YouTube's clock. 0 until the file is open: its [offsetSec] alone is no length. */
internal fun songLengthMs(fileSec: Double, offsetSec: Double): Long = if (fileSec > 0) ((fileSec - offsetSec) * 1000).toLong().coerceAtLeast(0L) else 0L
