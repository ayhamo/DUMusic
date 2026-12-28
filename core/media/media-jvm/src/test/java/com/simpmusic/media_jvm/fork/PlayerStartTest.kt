/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork

import com.maxrave.domain.fork.ForkPrefs
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.StreamRepository
import com.simpmusic.media_jvm.fork.addons.PcCopies
import com.simpmusic.media_jvm.mpv.MpvPlayerAdapter
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.simpmusic.fork.addonplay.pcAddons
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList

/** Our settings answer the player at once, on another thread than the one still creating it. */
class PlayerStartTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val failures = CopyOnWriteArrayList<Throwable>()

    // Unconfined: each answer comes inside the constructor, the earliest moment there is.
    private val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob() + CoroutineExceptionHandler { _, failure -> failures += failure })

    private val settings =
        fake<DataStoreManager> { name, first ->
            if (name == "getString" && (first == ForkPrefs.SURROUND_PASSTHROUGH || first == ForkPrefs.CROSSFADE_ON_SKIP)) {
                flowOf(DataStoreManager.TRUE)
            } else {
                emptyFlow<Any>()
            }
        }

    private inline fun <reified T> fake(crossinline answer: (name: String, first: Any?) -> Flow<*>): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            check(method.returnType == Flow::class.java) { "unexpected ${method.name}" }
            answer(method.name, args?.firstOrNull())
        } as T

    @After
    fun close() {
        scope.cancel()
        SurroundOutput.enabled = false
    }

    @Test
    fun `a player starts with both of our switches on`() {
        SurroundOutput.enabled = false
        val streams = fake<StreamRepository> { _, _ -> emptyFlow<Any>() }
        val player = MpvPlayerAdapter(scope, settings, streams, PcCopies(pcAddons(folder.root), streams))
        assertEquals(emptyList<Throwable>(), failures.toList())
        assertTrue(SurroundOutput.enabled)
        // Told before its property was there, the answer would have been overwritten with "off".
        val onSkip = MpvPlayerAdapter::class.java.getDeclaredField("crossfadeOnSkip").apply { isAccessible = true }
        assertTrue(onSkip.getBoolean(player))
    }
}
