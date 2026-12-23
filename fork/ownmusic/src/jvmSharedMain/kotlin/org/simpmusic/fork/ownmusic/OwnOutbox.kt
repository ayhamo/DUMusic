package org.simpmusic.fork.ownmusic

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Decides when to send what waits for the servers: at the start, after every new thing, and while
 * something is left also when [networkBack] says so and every now and then. Rests when nothing waits.
 *
 * @param flush sends, and gives how much is left
 */
internal class OwnOutbox(
    private val scope: CoroutineScope,
    private val networkBack: Flow<Unit>,
    private val firstPause: Duration = 15.seconds,
    private val longestPause: Duration = 5.minutes,
    private val flush: suspend () -> Int,
) {
    private val nudges = Channel<Unit>(Channel.CONFLATED)
    private val running = AtomicBoolean()

    /** Sends now. */
    fun nudge() {
        nudges.trySend(Unit)
        if (running.compareAndSet(false, true)) scope.launch { run() }
    }

    private suspend fun run() {
        var pause = firstPause
        while (true) {
            nudges.tryReceive()
            if (flush() == 0) {
                pause = firstPause
                nudges.receive()
            } else {
                val woken = withTimeoutOrNull(pause) { merge(networkBack, nudges.receiveAsFlow()).first() }
                pause = if (woken == null) (pause * 2).coerceAtMost(longestPause) else firstPause
            }
        }
    }
}
