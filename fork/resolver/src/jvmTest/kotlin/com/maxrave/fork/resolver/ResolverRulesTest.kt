/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.resolver

import com.metrolist.innertubex.extraction.AudioQuality
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResolverRulesTest {
    @Test
    fun theProbeReadsPastTheFirstMegabyteWhenThereIsOne() {
        assertEquals(1024L * 1024, probeStart(3_000_000))
        assertEquals(0, probeStart(1_050_000))
        assertEquals(0, probeStart(null))
    }

    @Test
    fun aFailureIsLoggedWithoutItsAddress() {
        val e = IllegalStateException("timeout [url=https://x.googlevideo.com/v?ip=1.2.3.4]", IllegalArgumentException("https://x"))
        assertEquals("IllegalStateException < IllegalArgumentException", forLog(e))
    }

    @Test
    fun readsAnExactQueryName() {
        assertEquals("251", queryOf("https://x/v?aitags=1&itag=251&clen=5", "itag"))
        assertNull(queryOf("https://x/v?aitags=1", "itag"))
    }

    @Test
    fun everyQualitySettingHasItsAsk() {
        assertEquals(AudioQuality.LOW, qualityFor(250))
        assertEquals(AudioQuality.AUTO, qualityFor(251))
        assertEquals(AudioQuality.HIGH, qualityFor(774))
    }

    @Test
    fun keepsOnlyTheNewestPlayersAndWorksWithoutAFolder() {
        val dir = Files.createTempDirectory("fork-resolver-test").toFile()
        try {
            val files = ResolverFiles()
            files.writePlayer("lost", "x")
            assertNull(files.readPlayer("lost"))
            files.dir = dir.path
            repeat(5) { n ->
                files.writePlayer("../p$n", "code $n")
                dir.resolve("fork-resolver").listFiles()!!.first { it.readText() == "code $n" }.setLastModified(1_000_000L * (n + 1))
            }
            assertEquals("code 4", files.readPlayer("../p4"))
            assertTrue(FileSystem.SYSTEM.list(dir.toOkioPath()).single().name == "fork-resolver")
            assertEquals(3, dir.resolve("fork-resolver").list()!!.size)
        } finally {
            dir.deleteRecursively()
        }
    }
}
