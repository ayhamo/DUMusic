/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds

class LatestRequestTest {
    private val answers = mutableListOf<String>()

    @Test
    fun fastTypingAsksOnlyForTheLastText() {
        runBlocking {
            val requests = LatestRequest(this, 50.milliseconds)
            listOf("a", "ab", "abc").forEach { text -> requests.start { answers += text } }
        }
        assertEquals(listOf("abc"), answers)
    }

    @Test
    fun aSlowAnswerDoesNotReplaceANewerOne() {
        runBlocking {
            val requests = LatestRequest(this, 1.milliseconds)
            requests.start {
                delay(10_000)
                answers += "old"
            }
            delay(100)
            requests.start { answers += "new" }
        }
        assertEquals(listOf("new"), answers)
    }

    @Test
    fun aCancelledRequestNeverAnswers() {
        runBlocking {
            val requests = LatestRequest(this, 20.milliseconds)
            requests.start { answers += "late" }
            requests.cancel()
        }
        assertEquals(emptyList(), answers)
    }
}
