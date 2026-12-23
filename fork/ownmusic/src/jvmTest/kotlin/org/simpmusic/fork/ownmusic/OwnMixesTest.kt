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

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Mixes
import org.simpmusic.fork.sources.model.ArtistCredit
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Listing
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnMixesTest {
    /** [similar] by item; every song in [library] is called by its item's first letter. */
    private class Library(
        private val library: String,
        private val similar: Map<String, String> = emptyMap(),
        withRadio: Boolean = true,
    ) : MusicSource by TestSource({ error("not in this test") }) {
        override val songOrders = listOf(SongOrder.Name, SongOrder.Random)

        fun named(items: String) = items.split(' ').filter { it.isNotEmpty() }.map { item ->
            SourceSong(key(item), item.take(1), listOf(ArtistCredit("A")), genres = listOf(if (item.endsWith("r")) "Rock" else "Pop"))
        }

        override suspend fun song(key: SourceKey) = named(key.item).single()

        override suspend fun songs(order: SongOrder, page: Page) = Listing(named(library), next = null)

        override val mixes = if (!withRadio) null else object : Mixes {
            override val kinds = setOf(ItemKind.Song, ItemKind.Artist)

            override suspend fun similar(to: SourceKey, count: Int) = named(similar[to.item].orEmpty())
        }
    }

    private fun MixPart?.items() = this?.songs?.joinToString(" ") { it.key.item }

    @Test
    fun `an Instant Mix has its song first, the server's order and no recording twice`(): Unit = runBlocking {
        val source = Library("", mapOf("a1" to "b1 a2 c1 b2 a1", "c1" to "a3 d1 b1 e1", "e1" to "a1"))
        val radio = OwnMixes { source }
        val first = assertNotNull(radio.start(key("a1")))
        assertEquals("a1 b1 c1", first.items())
        val second = radio.more(key("a1").toString(), first.next)
        assertEquals("d1 e1", second.items())
        assertNull(radio.more(key("a1").toString(), second!!.next), "nothing new and no other songs")
    }

    @Test
    fun `without anything similar there is no mix`(): Unit = runBlocking {
        val source = Library("x1 y1", mapOf("a1" to "a1 a2"))
        assertNull(OwnMixes { source }.start(key("a1")))
        assertNull(OwnMixes { source }.start(key("z1")))
        assertNull(OwnMixes { null }.start(key("a1")))
    }

    @Test
    fun `an artist's radio goes on under its first song`(): Unit = runBlocking {
        val source = Library("", mapOf("artist" to "a1 b1", "b1" to "a1 c1"))
        val radio = OwnMixes { source }
        val part = assertNotNull(radio.start(SourceKey("test", ItemKind.Artist, "artist")))
        assertEquals("a1 b1", part.items())
        assertEquals("c1", radio.more(key("a1").toString(), part.next).items())
    }

    @Test
    fun `an endless queue falls back to other songs, the same genre first`(): Unit = runBlocking {
        val source = Library("b1 c1r a1r d1", withRadio = false)
        val radio = OwnMixes { source }
        assertEquals("c1r b1 d1", radio.playOn(key("a1r")).items())
        assertFalse(radio.canStart(key("a1r")))
        assertTrue(OwnMixes { Library("") }.canStart(key("a1")))
    }

    private companion object {
        fun key(item: String) = SourceKey("test", ItemKind.Song, item)
    }
}
