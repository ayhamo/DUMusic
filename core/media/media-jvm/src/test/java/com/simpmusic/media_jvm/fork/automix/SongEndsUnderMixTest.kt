/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.data.player.GenericMediaMetadata
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.StreamRepository
import com.simpmusic.media_jvm.fork.addons.PcCopies
import com.simpmusic.media_jvm.mpv.MpvPlayer
import com.simpmusic.media_jvm.mpv.MpvPlayerAdapter
import com.simpmusic.media_jvm.mpv.MpvPlayerEventAdapter
import fork.automix.plan.ForkV2Automix
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.simpmusic.fork.addonplay.pcAddons

/** The outgoing song's own player ends or fails while its mix is what is heard: nothing happens until the mix is over. */
class SongEndsUnderMixTest {
    @get:Rule
    val folder = TemporaryFolder()

    // Unconfined: what an event starts has happened when the event returns
    private val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())

    private inline fun <reified T> fake(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            check(method.returnType == Flow::class.java) { "unexpected ${method.name}" }
            emptyFlow<Any>()
        } as T

    private fun Any.field(name: String) = javaClass.getDeclaredField(name).apply { isAccessible = true }

    private val streams = fake<StreamRepository>()
    private val adapter by lazy { MpvPlayerAdapter(scope, fake<DataStoreManager>(), streams, PcCopies(pcAddons(folder.root), streams)) }
    private val automix by lazy { adapter.field("automix").get(adapter) as MpvAutomix }
    private val state get() = adapter.field("internalState").get(adapter).toString()

    /** A player without libmpv: made past its constructor, and released, so that it asks nobody anything. */
    private val player: MpvPlayer =
        Class.forName("sun.misc.Unsafe").let { unsafe ->
            val it = unsafe.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
            unsafe.getMethod("allocateInstance", Class::class.java).invoke(it, MpvPlayer::class.java) as MpvPlayer
        }.apply { field("isReleased").setBoolean(this, true) }

    private fun events(heard: Boolean): MpvPlayerEventAdapter {
        adapter.field("currentPlayer").set(adapter, player)
        automix.field("heard").setBoolean(automix, heard)
        MpvPlayerAdapter::class.java.getDeclaredMethod("setupPlayerEventsInternal", MpvPlayer::class.java).apply { isAccessible = true }.invoke(adapter, player)
        return player.field("eventListener").get(player) as MpvPlayerEventAdapter
    }

    @After
    fun close() = scope.cancel()

    @Test
    fun anEndCountsOnlyOnceTheMixIsGivenUp() {
        events(heard = true).finished(player)
        assertEquals("IDLE", state)
        automix.cancel()
        assertEquals("ENDED", state)
    }

    @Test
    fun soDoesAnError() {
        events(heard = true).error(player)
        assertEquals("IDLE", state)
        automix.cancel()
        assertEquals("ERROR", state)
    }

    @Test
    fun aMixWhoseNextSongIsGoneIsNoLongerWaitedFor() {
        var later: String? = "a"
        ForkV2Automix.mixedLater = { later = it }
        try {
            assertFalse(automix.tick(player, GenericMediaItem("a", null, GenericMediaMetadata.EMPTY), null, plainSpeed = true))
            assertEquals(null, later)
        } finally {
            ForkV2Automix.mixedLater = null
        }
    }

    @Test
    fun withoutAMixAnEndCountsAtOnce() {
        events(heard = false).finished(player)
        assertEquals("ENDED", state)
    }
}
