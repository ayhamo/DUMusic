/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OptionalTest {
    @Test
    fun aTimeoutIsAMissingPart() {
        assertEquals(1, optional("part") { 1 })
        assertNull(optional<Int>("part") { throw IOException("gone") })
        assertNull(optional<Int>("part") { throw SocketTimeoutException("timeout") })
        assertNull(optional<Int>("part") { throw InterruptedIOException("timeout") })
    }

    @Test
    fun aCancelledSearchStops() {
        assertFailsWith<InterruptedException> { optional<Int>("part") { throw InterruptedException() } }
        try {
            assertFailsWith<InterruptedIOException> {
                optional<Int>("part") {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException("interrupted")
                }
            }
        } finally {
            assertTrue(Thread.interrupted())
        }
    }
}
