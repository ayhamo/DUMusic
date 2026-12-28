/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.StreamRepository
import com.simpmusic.media_jvm.fork.addons.PcCopies
import com.simpmusic.media_jvm.mpv.MpvPlayer
import com.simpmusic.media_jvm.mpv.MpvPlayerAdapter
import fork.analysis.RenderedMix
import java.lang.reflect.Proxy
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.simpmusic.fork.addonplay.pcAddons

/** The mix's player is kept for [InStep.SENT_MS] after the hand-over. A press in that time lets go of it at once. */
class PressedAtHandOverTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val service = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(service + SupervisorJob())

    private inline fun <reified T> fake(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            check(method.returnType == Flow::class.java) { "unexpected ${method.name}" }
            emptyFlow<Any>()
        } as T

    private fun Any.field(name: String) = javaClass.getDeclaredField(name).apply { isAccessible = true }

    private fun unmadeOf(type: Class<*>): Any =
        Class.forName("sun.misc.Unsafe").let { unsafe ->
            val it = unsafe.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
            unsafe.getMethod("allocateInstance", Class::class.java).invoke(it, type)
        }

    private inline fun <reified T> unmade(): T = unmadeOf(T::class.java) as T

    /** A player without libmpv: what it is told goes nowhere. */
    private fun player(released: Boolean) =
        unmade<MpvPlayer>().apply {
            field("volumeLock").set(this, Any())
            field("passthrough").set(this, unmadeOf(field("passthrough").type)) // off
            field("isReleased").setBoolean(this, released)
        }

    @After
    fun close() {
        scope.cancel()
        service.close()
    }

    private fun pressed(press: MpvPlayerAdapter.() -> Unit) =
        runBlocking {
            val streams = fake<StreamRepository>()
            val adapter = MpvPlayerAdapter(scope, fake<DataStoreManager>(), streams, PcCopies(pcAddons(folder.root), streams))
            val automix = adapter.field("automix").get(adapter) as MpvAutomix
            val ofTheMix = player(released = false)
            val incoming = player(released = true)
            lateinit var handing: Job
            withContext(service) {
                adapter.field("currentPlayer").set(adapter, player(released = true))
                adapter.field("secondaryPlayer").set(adapter, incoming)
                adapter.field("isCrossfading").setBoolean(adapter, true)
                automix.field("rendered").set(automix, unmade<RenderedMix>())
                automix.field("player").set(automix, ofTheMix)
                automix.field("mixing").setBoolean(automix, true)
                automix.field("lost").setBoolean(automix, true) // straight to the passing on
                handing = scope.launch { automix.handOver(incoming) }
                adapter.field("crossfadeJob").set(adapter, handing)
            }
            delay(200) // passed on, and waiting
            assertTrue(handing.isActive)
            assertFalse(ofTheMix.isReleased)
            adapter.press()
            withTimeout(200) { while (adapter.field("isCrossfading").getBoolean(adapter)) delay(5) }
            withContext(service) {
                assertTrue(handing.isCompleted)
                assertTrue("the mix's player is left over", ofTheMix.isReleased)
                assertNull(automix.player)
                assertFalse(automix.mixing)
                assertSame(incoming, adapter.field("currentPlayer").get(adapter))
                assertNull(adapter.field("secondaryPlayer").get(adapter))
            }
        }

    @Test
    fun pause() = pressed { pause() }

    @Test
    fun seek() = pressed { seekTo(30_000L) }

    @Test
    fun next() = pressed { seekToNext() }

    @Test
    fun leftAloneItIsLetGoOfOnceTheChangeIsHeard() =
        runBlocking {
            assertEquals(500L, InStep.SENT_MS)
            val streams = fake<StreamRepository>()
            val adapter = MpvPlayerAdapter(scope, fake<DataStoreManager>(), streams, PcCopies(pcAddons(folder.root), streams))
            val automix = adapter.field("automix").get(adapter) as MpvAutomix
            val ofTheMix = player(released = false)
            withContext(service) {
                automix.field("rendered").set(automix, unmade<RenderedMix>())
                automix.field("player").set(automix, ofTheMix)
                automix.field("mixing").setBoolean(automix, true)
                automix.field("lost").setBoolean(automix, true)
                withTimeout(2000) { automix.handOver(player(released = true)) }
                assertTrue(ofTheMix.isReleased)
                assertFalse(automix.mixing)
            }
        }
}
