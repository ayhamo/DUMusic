/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The editor's override store ([ForkV2OverrideStore], editor.md §1): what a save writes, Reset, the
 * 300-unlocked cap by `savedAt` with locks exempt and capped on their own, and the persisted JSON. The spec's own cases are in ForkV2EditorCasesTest.
 */
class ForkV2OverrideStoreTest {

    private var t = 1_000L

    @AfterTest
    fun clear() {
        ForkV2OverrideStore.clear()
    }

    private fun installed(saved: String? = null): MutableList<String> {
        val writes = ArrayList<String>()
        ForkV2OverrideStore.install(load = { saved }, save = { writes += it })
        ForkV2OverrideStore.clock = { t++ }
        return writes
    }

    private fun preset(p: String, bars: Int = 0) = ForkV2MixOverride().also {
        it.preset = p
        it.bars = bars
    }

    @Test
    fun aSaveIsNormalizedStampedAndPersisted() {
        val writes = installed()
        val before = ForkV2OverrideStore.changes.value
        val o = preset("smooth", 3) // 3 bars is no length the editor offers
        o.family = "blend" // dropped by a preset
        assertNull(ForkV2OverrideStore.put("a", "b", o))
        val got = ForkV2OverrideStore.get("a", "b")!!
        assertEquals("smooth", got.preset)
        assertEquals(0, got.bars)
        assertNull(got.family)
        assertEquals(ForkV2OverrideStore.ENGINE, got.engine)
        assertEquals(1_000L, got.savedAt)
        assertTrue(ForkV2OverrideStore.changes.value > before)
        assertEquals("""{"a>b":{"v":1,"preset":"smooth","engine":3,"savedAt":1000}}""", writes.last())
        // get hands out a copy: changing it changes nothing stored
        got.preset = "slam"
        assertEquals("smooth", ForkV2OverrideStore.get("a", "b")!!.preset)
    }

    @Test
    fun resetAndAnAllAutoSaveDropThePair() {
        val writes = installed()
        ForkV2OverrideStore.put("a", "b", preset("rise"))
        ForkV2OverrideStore.reset("a", "b")
        assertNull(ForkV2OverrideStore.get("a", "b"))
        assertEquals("{}", writes.last())
        ForkV2OverrideStore.put("a", "b", preset("rise"))
        ForkV2OverrideStore.put("a", "b", preset("auto"))
        assertNull(ForkV2OverrideStore.get("a", "b"), "Auto is the reset")
    }

    /** editor.md §1, ruled 2026-12-11 [all]: no cap, every override is kept (500 unlocked and 500 locked until then). */
    @Test
    fun everyOverrideIsKeptLockedOrNot() {
        installed()
        var n = 10_000L
        ForkV2OverrideStore.clock = { n++ }
        for (i in 0 until 1200) ForkV2OverrideStore.put("p$i", "x", preset("melt"))
        for (i in 0 until 700) {
            ForkV2OverrideStore.put("L$i", "x", preset("slam"))
            assertNull(ForkV2OverrideStore.setLocked("L$i", "x", true), "no lock is refused")
        }
        val m = ForkV2OverrideStore.overrides.value
        assertEquals(1900, m.size)
        assertNotNull(ForkV2OverrideStore.get("p0", "x"), "the oldest unlocked one is kept")
        assertEquals(700, m.values.count { it.lock })
        assertNull(ForkV2OverrideStore.setLocked("L0", "x", false))
        assertFalse(ForkV2OverrideStore.get("L0", "x")!!.lock)
    }

    @Test
    fun aLockNeedsAnEdit() {
        installed()
        assertEquals(ForkV2OverrideStore.NOTHING_TO_LOCK, ForkV2OverrideStore.setLocked("a", "b", true))
        assertNull(ForkV2OverrideStore.setLocked("a", "b", false))
        assertNull(ForkV2OverrideStore.get("a", "b"))
    }

    @Test
    fun theSavedMapLoadsBackSkippingWhatItCantRead() {
        installed(
            """{"a>b":{"v":1,"preset":"wave","lock":true,"engine":3,"savedAt":7},"nokey":{"preset":"wave"},""" +
                """"c>d":{"preset":"wobble"},"e>f":{"style":"filter","bars":16},"g>h":3}""",
        )
        val m = ForkV2OverrideStore.overrides.value
        assertEquals(setOf("a>b", "e>f"), m.keys)
        assertTrue(m["a>b"]!!.lock)
        assertEquals(7L, m["a>b"]!!.savedAt)
        assertEquals("filter", m["e>f"]!!.family, "a {style, bars} value migrates as it is read")
        installed("not json")
        assertTrue(ForkV2OverrideStore.overrides.value.isEmpty())
    }

    /** Text that isn't a saved map, or a read that fails: nothing is changed or written over it until it can be read. */
    @Test
    fun whatCannotBeReadIsNeverWrittenOver() {
        var saved: () -> String? = { "not json" }
        val writes = ArrayList<String>()
        ForkV2OverrideStore.install(load = { saved() }, save = { writes += it })
        fun refused() {
            assertEquals(ForkV2OverrideStore.Trouble.UNREADABLE, ForkV2OverrideStore.trouble)
            assertEquals(ForkV2OverrideStore.CANNOT_READ, ForkV2OverrideStore.put("a", "b", preset("wave")))
            assertEquals(listOf<String?>(ForkV2OverrideStore.CANNOT_READ), ForkV2OverrideStore.putAll(listOf(ForkV2OverrideStore.Put("a", "b", preset("wave")))))
            ForkV2OverrideStore.reset("a", "b")
            assertTrue(ForkV2OverrideStore.overrides.value.isEmpty() && writes.isEmpty())
            assertFalse(ForkV2OverrideStore.saveAgain())
        }
        refused()
        saved = { "[]" }
        refused()
        saved = { error("locked by another program") }
        refused()

        saved = { """{"c>d":{"preset":"slam"}}""" }
        assertNull(ForkV2OverrideStore.put("a", "b", preset("wave")), "it can be read again")
        assertEquals(setOf("c>d", "a>b"), ForkV2OverrideStore.overrides.value.keys)
        assertNull(ForkV2OverrideStore.trouble)
        assertTrue("c>d" in writes.single() && "a>b" in writes.single())
    }

    @Test
    fun anEmptyFileIsNoTrouble() {
        for (text in listOf(null, "", "{}")) {
            val writes = installed(text)
            assertNull(ForkV2OverrideStore.put("a", "b", preset("wave")))
            assertEquals(1, writes.size)
        }
    }

    @Test
    fun aFailedWriteIsToldUntilOneWorks() {
        var full = true
        val writes = ArrayList<String>()
        ForkV2OverrideStore.install(load = { null }, save = { if (full) error("disk full") else writes += it })
        assertNull(ForkV2OverrideStore.put("a", "b", preset("wave")))
        assertEquals(ForkV2OverrideStore.Trouble.NOT_WRITTEN, ForkV2OverrideStore.trouble)
        assertNotNull(ForkV2OverrideStore.get("a", "b"), "it plays all the same")
        assertFalse(ForkV2OverrideStore.saveAgain())
        full = false
        assertTrue(ForkV2OverrideStore.saveAgain())
        assertNull(ForkV2OverrideStore.trouble)
        assertTrue("a>b" in writes.single())
    }

    @Test
    fun pairKeysBothWays() {
        assertEquals("a>b", ForkV2OverrideStore.pairKey("a", "b"))
        assertEquals("x-1" to "y-2", ForkV2OverrideStore.idsOf("x-1>y-2"))
        assertEquals("x-1" to "y-2", ForkV2OverrideStore.idsOf("x-1->y-2"))
        assertNull(ForkV2OverrideStore.idsOf("nokey"))
    }

    /**
     * putAll (a mix file's import, audit 2026-11-28 area 3 #3) leaves the map, the saved JSON and the refusals as put
     * in a loop does over the same input: a pair given twice, an all-Auto edit dropping its pair, an edit taking a
     * pair's lock off, locks and more pairs than the old caps held (none refused since 2026-12-11). It saves and bumps
     * once, not per pair.
     */
    @Test
    fun putAllIsPutInALoop() {
        fun seed(): MutableList<String> {
            t = 1_000L
            val writes = installed()
            for (i in 0 until 520) ForkV2OverrideStore.put("L$i", "x", preset("rise").also { it.lock = true })
            for (i in 0 until 480) ForkV2OverrideStore.put("U$i", "x", preset("smooth", 8))
            return writes
        }
        val batch = ArrayList<ForkV2OverrideStore.Put>()
        for (i in 0 until 40) batch += ForkV2OverrideStore.Put("N$i", "y", preset(if (i % 2 == 0) "wave" else "slam"))
        batch += ForkV2OverrideStore.Put("L5", "x", preset("slam")) // the lock taken off by the edit
        for (i in 0 until 6) batch += ForkV2OverrideStore.Put("K$i", "y", preset("rise").also { it.lock = true })
        batch += ForkV2OverrideStore.Put("N3", "y", preset("wave", 16)) // the same pair again: the later one stands
        batch += ForkV2OverrideStore.Put("U7", "x", ForkV2MixOverride()) // all Auto: dropped
        batch += ForkV2OverrideStore.Put("U0", "x", preset("rise").also { it.lock = true })

        seed()
        val loopRefusals = batch.map { ForkV2OverrideStore.put(it.fromId, it.toId, it.override.copy()) }
        val loopMap = ForkV2OverrideStore.encode(ForkV2OverrideStore.overrides.value)
        ForkV2OverrideStore.clear()

        val writes = seed()
        val savesBefore = writes.size
        val changesBefore = ForkV2OverrideStore.changes.value
        val refusals = ForkV2OverrideStore.putAll(batch.map { ForkV2OverrideStore.Put(it.fromId, it.toId, it.override.copy()) })
        assertEquals(loopRefusals, refusals)
        assertEquals(loopMap, ForkV2OverrideStore.encode(ForkV2OverrideStore.overrides.value))
        assertEquals(loopMap, writes.last())
        assertEquals(1, writes.size - savesBefore, "saved once")
        assertEquals(changesBefore + 1, ForkV2OverrideStore.changes.value, "one bump")
        assertTrue(refusals.all { it == null }, "nothing refused")
        assertEquals(520 + 480 + 40 + 6 - 1, ForkV2OverrideStore.overrides.value.size)
        assertEquals(520 - 1 + 6 + 1, ForkV2OverrideStore.overrides.value.values.count { it.lock })
        assertNull(ForkV2OverrideStore.get("U7", "x"))
        assertEquals(16, ForkV2OverrideStore.get("N3", "y")!!.bars)
        assertTrue(ForkV2OverrideStore.putAll(emptyList()).isEmpty())
    }
}
