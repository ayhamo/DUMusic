/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

import kotlin.test.Test
import kotlin.test.assertFailsWith

class RequestPauseTest {
    private var now = 1_000_000_000_000L
    private val pause = RequestPause({ now }, { 5_000L })

    private fun waits(ms: Long) {
        now += ms - 1
        assertFailsWith<TooManyRequestsException> { pause.check() }
        now += 1
        pause.check()
    }

    private fun refused(retryAfter: String?) {
        assertFailsWith<TooManyRequestsException> { pause.answered(429, retryAfter) }
    }

    @Test
    fun otherAnswersChangeNothing() {
        pause.answered(200, null)
        pause.answered(503, "120")
        pause.check()
    }

    @Test
    fun waitsAMinuteAndTheExtraWhenNothingIsSaid() {
        refused(null)
        waits(65_000)
        refused("soon")
        waits(65_000)
    }

    @Test
    fun waitsAsLongAsTheServiceSays() {
        refused("120")
        waits(125_000)
    }

    @Test
    fun waitsUntilTheDateTheServiceNames() {
        // [now] is 2001-09-09 01:46:40
        refused("Sun, 09 Sep 2001 01:48:20 GMT")
        waits(105_000)
    }

    @Test
    fun neverLongerThanAnHour() {
        refused("99999999999")
        waits(3_605_000)
    }

    @Test
    fun aShorterAnswerDoesNotCutTheWait() {
        refused("120")
        refused("1")
        waits(125_000)
    }
}
