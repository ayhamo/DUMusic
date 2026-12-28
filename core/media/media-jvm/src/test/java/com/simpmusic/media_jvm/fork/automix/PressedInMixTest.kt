/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.data.player.GenericMediaMetadata
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.StreamRepository
import com.simpmusic.media_jvm.fork.addons.PcCopies
import com.simpmusic.media_jvm.mpv.MpvPlayer
import com.simpmusic.media_jvm.mpv.MpvPlayerAdapter
import fork.analysis.RenderedMix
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

/** Next and Previous while a mix plays a song that has no player yet and isn't named: they go by the song that is heard. */
class PressedInMixTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())

    private inline fun <reified T> fake(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            check(method.returnType == Flow::class.java) { "unexpected ${method.name}" }
            emptyFlow<Any>()
        } as T

    private fun Any.field(name: String) = javaClass.getDeclaredField(name).apply { isAccessible = true }

    private fun unmade(type: Class<*>): Any =
        Class.forName("sun.misc.Unsafe").let { unsafe ->
            val it = unsafe.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
            unsafe.getMethod("allocateInstance", Class::class.java).invoke(it, type)
        }

    @After
    fun close() = scope.cancel()

    /** The song and the second it goes on at, 70 s into song 1 of 0, 1, 2. */
    private fun pressed(press: MpvPlayerAdapter.() -> Unit): Pair<Int, Long> {
        val streams = fake<StreamRepository>()
        val adapter = MpvPlayerAdapter(scope, fake<DataStoreManager>(), streams, PcCopies(pcAddons(folder.root), streams))
        val automix = adapter.field("automix").get(adapter)
        val songs = List(3) { GenericMediaItem("song$it", null, GenericMediaMetadata.EMPTY) }
        @Suppress("UNCHECKED_CAST")
        (adapter.field("playlist").get(adapter) as MutableList<GenericMediaItem>) += songs
        adapter.field("localCurrentMediaItemIndex").setInt(adapter, 0)
        adapter.field("mixedItem").set(adapter, songs[1] to 1)
        adapter.field("currentPlayer").set(adapter, unmade(MpvPlayer::class.java).apply { field("isReleased").setBoolean(this, true) })
        adapter.field("isCrossfading").setBoolean(adapter, true)
        automix.field("rendered").set(automix, unmade(RenderedMix::class.java).apply { field("incomingAtSettled").setDouble(this, 70.0) })
        automix.field("mixing").setBoolean(automix, true)
        adapter.press()
        assertFalse("the mix is over", adapter.field("isCrossfading").getBoolean(adapter))
        return adapter.field("localCurrentMediaItemIndex").getInt(adapter) to adapter.field("cachedPosition").getLong(adapter)
    }

    @Test
    fun `Next goes on with the song that is heard, where it is`() = assertEquals(1 to 70_000L, pressed { seekToNext() })

    @Test
    fun `Previous starts it again`() {
        assertEquals(1 to 0L, pressed { seekToPrevious() })
        assertEquals(1 to 0L, pressed { seekToPreviousMediaItem() })
    }
}
