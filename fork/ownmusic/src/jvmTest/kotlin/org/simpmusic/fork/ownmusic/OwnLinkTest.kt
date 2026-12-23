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
package org.simpmusic.fork.ownmusic

import org.simpmusic.fork.ownmusic.kept.Link
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.simpmusic.fork.sources.Problem
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

class OwnLinkTest {
    private val folder = Files.createTempDirectory("own-link").toFile()
    private val scope = CoroutineScope(Dispatchers.Default)

    @AfterTest
    fun clean() {
        scope.cancel()
        folder.deleteRecursively()
    }

    private suspend fun until(condition: () -> Boolean) = withTimeout(5_000) { while (!condition()) delay(5) }

    @Test
    fun `what waits is sent when the network is back`(): Unit = runBlocking {
        val server = FakeServer()
        val sources = server.added(folder)
        val back = MutableSharedFlow<Unit>()
        val link = OwnLink(sources, OwnHearts(sources, folder.resolve("hearts.txt")), OwnMixes { sources.of(it) }, back, scope)
        server.problem = Problem.Unreachable
        link.setHeart(server.song("1").toString(), true)
        until { back.subscriptionCount.value == 1 }
        server.problem = null
        back.emit(Unit)
        until { server.liked["1"] == true }
    }

    @Test
    fun `a play and what plays now reach the song's server`(): Unit = runBlocking {
        val server = FakeServer()
        val sources = server.added(folder)
        val link = OwnLink(sources, OwnHearts(sources, folder.resolve("hearts.txt")), OwnMixes { sources.of(it) }, emptyFlow(), scope)
        link.playing(server.song("1").toString())
        link.heard(server.song("1").toString(), 7)
        until { server.played.isNotEmpty() && server.shown.isNotEmpty() }
        assertEquals(listOf("1" to 7L), server.played.toList())
        link.playing("dQw4w9WgXcQ")
        link.heard("own:song:other:1", 7)
        assertNull(link.heart("dQw4w9WgXcQ"))
        assertEquals(1, server.played.size)
    }

    @Test
    fun `the outbox tries again while something waits and then rests`(): Unit = runBlocking {
        val tries = AtomicInteger()
        val outbox = OwnOutbox(scope, emptyFlow(), 5.milliseconds, 10.milliseconds) { if (tries.incrementAndGet() < 5) 1 else 0 }
        outbox.nudge()
        until { tries.get() == 5 }
        delay(60)
        assertEquals(5, tries.get())
        outbox.nudge()
        until { tries.get() == 6 }
    }

    @Test
    fun `a nudge doesn't wait for the pause`(): Unit = runBlocking {
        val tries = AtomicInteger()
        val outbox = OwnOutbox(scope, emptyFlow(), 1.hours, 1.hours) { tries.incrementAndGet() }
        outbox.nudge()
        until { tries.get() == 1 }
        outbox.nudge()
        until { tries.get() == 2 }
    }

    @Test
    fun `servers are back when there is a network and offline mode is off`(): Unit = runBlocking {
        val link = MutableStateFlow(Link.None)
        val offline = MutableStateFlow(true)
        val back = AtomicInteger()
        val waiting = scope.launch(Dispatchers.Unconfined) { networkBack(link, offline).collect { back.incrementAndGet() } }
        link.value = Link.Metered
        delay(50)
        assertEquals(0, back.get())
        offline.value = false
        until { back.get() == 1 }
        link.value = Link.Free
        delay(50)
        assertEquals(1, back.get(), "it was there all along")
        waiting.cancel()
    }

    @Test
    fun `storage that fails doesn't end the outbox`(): Unit = runBlocking {
        val tries = AtomicInteger()
        val outbox = OwnOutbox(scope, emptyFlow(), 5.milliseconds, 10.milliseconds) { if (tries.incrementAndGet() < 3) throw IOException("full") else 0 }
        outbox.nudge()
        until { tries.get() == 3 }
    }
}
