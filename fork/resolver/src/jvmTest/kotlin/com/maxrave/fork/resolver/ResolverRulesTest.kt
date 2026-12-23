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
