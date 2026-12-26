/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class AddedNextTest {
    /** Equal by name, like two copies of one song in a queue. */
    private data class Song(val name: String)

    /** The queue the way both players keep it. */
    private class Queue(names: String) {
        val added = AddedNext<Song>()
        val songs = names.map { Song(it.toString()) }.toMutableList()
        var current = 0
        var order: MutableList<Int>? = null

        private fun played() = order?.map { songs[it] } ?: songs.toList()

        private fun place() = order?.indexOf(current) ?: current

        private fun countNext() = added.countFrom(place() + 1) { played().getOrNull(it) }

        fun playNext(name: String) = insert(name, 0)

        fun addAfterAdded(name: String) = insert(name, countNext())

        private fun insert(
            name: String,
            skipped: Int,
        ) {
            val song = Song(name)
            val shuffled = order
            val at = (shuffled?.get(place() + skipped) ?: (current + skipped)) + 1
            val placeInOrder = place() + skipped + 1
            songs.add(at, song)
            if (at <= current) current++
            if (shuffled != null) {
                for (i in shuffled.indices) if (shuffled[i] >= at) shuffled[i]++
                shuffled.add(placeInOrder, at)
            }
            added.add(song, skipped)
        }

        fun play(name: String) {
            current = songs.indexOfFirst { it.name == name }
            added.currentChanged(played(), place())
        }

        fun move(
            from: Int,
            to: Int,
            byHand: Boolean = true,
        ) {
            val shuffled = order
            if (shuffled != null) {
                shuffled.add(to, shuffled.removeAt(from))
            } else {
                val now = songs[current]
                songs.add(to, songs.removeAt(from))
                current = songs.indexOfFirst { it === now }
            }
            added.moved(played(), place(), to, byHand)
        }

        fun remove(name: String) {
            val at = songs.indexOfFirst { it.name == name }
            added.remove(songs.removeAt(at))
            if (at < current) current--
        }

        fun shuffle(seed: Int = 1) {
            order = added.shuffled(songs, current, Random(seed)).toMutableList()
        }

        fun unshuffle() {
            val places = added.unshuffled(songs, current)
            val old = songs.toList()
            places.forEachIndexed { i, from -> songs[i] = old[from] }
            current = places.indexOf(current)
            order = null
        }

        fun names() = played().joinToString("") { it.name }
    }

    private val seeds = 1..20

    @Test
    fun songsAddedOneByOnePlayInThatOrder() {
        val queue = Queue("abc")
        "xyz".forEach { queue.addAfterAdded(it.toString()) }
        assertEquals("axyzbc", queue.names())
        queue.playNext("n")
        assertEquals("anxyzbc", queue.names())
    }

    @Test
    fun theyStayNextWhenShuffleIsTurnedOn() {
        for (seed in seeds) {
            val queue = Queue("abcdef")
            queue.play("c")
            "xy".forEach { queue.addAfterAdded(it.toString()) }
            queue.shuffle(seed)
            assertEquals("cxy", queue.names().take(3))
            assertEquals("abcdefxy", queue.names().toList().sorted().joinToString(""))
        }
    }

    @Test
    fun songsAddedUnderShuffleAlsoPlayInThatOrder() {
        val queue = Queue("abcdef")
        queue.shuffle()
        "xyz".forEach { queue.addAfterAdded(it.toString()) }
        assertEquals("axyz", queue.names().take(4))
    }

    @Test
    fun theyStayNextWhenShuffleIsTurnedOff() {
        val queue = Queue("abcdef")
        queue.shuffle()
        "xy".forEach { queue.addAfterAdded(it.toString()) }
        // back to a song that stands elsewhere in the queue's own order
        queue.order = (listOf("e", "a", "x", "y").map { n -> queue.songs.indexOfFirst { it.name == n } }).let { first ->
            (first + (queue.songs.indices - first.toSet())).toMutableList()
        }
        queue.play("e")
        queue.unshuffle()
        assertEquals("abcdexyf", queue.names())
        assertEquals("e", queue.songs[queue.current].name)
    }

    @Test
    fun aSongDraggedToPlayNextUnderShuffleStaysThere() {
        val queue = Queue("abcdef")
        queue.shuffle()
        val from = queue.names().indexOf('f')
        queue.move(from, 1)
        queue.unshuffle()
        assertEquals("afbcde", queue.names())
    }

    @Test
    fun nothingAddedLeavesTheQueueInItsOwnOrder() {
        val queue = Queue("abcdef")
        queue.play("d")
        queue.shuffle()
        queue.unshuffle()
        assertEquals("abcdef", queue.names())
        assertEquals(3, queue.current)
    }

    @Test
    fun onePlayedIsAnOrdinarySongAgain() {
        val queue = Queue("abc")
        "xy".forEach { queue.addAfterAdded(it.toString()) }
        queue.play("x")
        queue.addAfterAdded("z")
        assertEquals("axyzbc", queue.names())
        queue.play("b")
        queue.addAfterAdded("w")
        assertEquals("axyzbwc", queue.names())
    }

    @Test
    fun goingBackKeepsThemNext() {
        val queue = Queue("abcd")
        queue.play("b")
        queue.addAfterAdded("x")
        queue.play("a")
        for (seed in seeds) {
            queue.shuffle(seed)
            assertEquals("ax", queue.names().take(2))
            queue.order = null
        }
    }

    @Test
    fun aMoveInsideTheGroupChangesItsOrder() {
        val queue = Queue("abc")
        "xyz".forEach { queue.addAfterAdded(it.toString()) }
        queue.move(1, 3)
        assertEquals("ayzxbc", queue.names())
        queue.shuffle()
        assertEquals("ayzx", queue.names().take(4))
    }

    @Test
    fun aMoveOutOfTheGroupLeavesIt() {
        val queue = Queue("abcd")
        "xy".forEach { queue.addAfterAdded(it.toString()) }
        queue.move(1, 4)
        assertEquals("aybcxd", queue.names())
        queue.addAfterAdded("z")
        assertEquals("ayzbcxd", queue.names())
    }

    @Test
    fun aSongMovedBetweenThemJoins() {
        val queue = Queue("abcd")
        "xy".forEach { queue.addAfterAdded(it.toString()) }
        queue.move(4, 2)
        assertEquals("axcybd", queue.names())
        queue.addAfterAdded("z")
        assertEquals("axcyzbd", queue.names())
    }

    @Test
    fun aSongMovedRightBehindThemDoesNot() {
        val queue = Queue("abcd")
        "xy".forEach { queue.addAfterAdded(it.toString()) }
        queue.move(4, 3)
        assertEquals("axycbd", queue.names())
        queue.addAfterAdded("z")
        assertEquals("axyzcbd", queue.names())
    }

    @Test
    fun aSongBestMixPutsNextDoesNotJoin() {
        val queue = Queue("abcd")
        queue.move(3, 1, byHand = false)
        assertEquals("adbc", queue.names())
        queue.addAfterAdded("z")
        assertEquals("azdbc", queue.names())
    }

    @Test
    fun aSongBestMixPutsBetweenThemDoesNotJoinEither() {
        val queue = Queue("abc")
        "xy".forEach { queue.addAfterAdded(it.toString()) }
        queue.move(3, 2, byHand = false)
        assertEquals("axbyc", queue.names())
        queue.addAfterAdded("z")
        assertEquals("axzbyc", queue.names())
    }

    @Test
    fun oneThatBestMixLeavesNextStaysOne() {
        val queue = Queue("abc")
        "xy".forEach { queue.addAfterAdded(it.toString()) }
        queue.move(2, 1, byHand = false)
        assertEquals("ayxbc", queue.names())
        queue.addAfterAdded("z")
        assertEquals("ayxzbc", queue.names())
    }

    @Test
    fun aRemovedOneIsForgotten() {
        val queue = Queue("abc")
        "xyz".forEach { queue.addAfterAdded(it.toString()) }
        queue.remove("y")
        queue.shuffle()
        assertEquals("axz", queue.names().take(3))
    }

    @Test
    fun aSecondCopyOfASongIsNotMistakenForIt() {
        val queue = Queue("abxc")
        queue.addAfterAdded("x")
        assertEquals("axbxc", queue.names())
        queue.play("a")
        queue.shuffle()
        assertEquals(listOf(0, 1), queue.order!!.take(2))
    }

    @Test
    fun aReplacedOneKeepsItsPlace() {
        val queue = Queue("abc")
        queue.addAfterAdded("x")
        val new = Song("n")
        queue.added.replace(queue.songs[1], new)
        queue.songs[1] = new
        queue.shuffle()
        assertEquals("an", queue.names().take(2))
    }

    @Test
    fun theSongACrossfadePickedCountsUntilItPlays() {
        val queue = Queue("abc")
        queue.added.fadesTo(queue.songs[1])
        queue.addAfterAdded("x")
        assertEquals("abxc", queue.names())
        queue.play("b")
        queue.addAfterAdded("y")
        assertEquals("abxyc", queue.names())
    }

    @Test
    fun aClearedQueueForgetsAll() {
        val queue = Queue("abc")
        queue.addAfterAdded("x")
        queue.added.clear()
        assertEquals(0, queue.added.countFrom(1) { queue.songs.getOrNull(it) })
    }
}
