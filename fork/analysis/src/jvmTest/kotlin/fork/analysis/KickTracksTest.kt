/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.automix.plan.ForkV2Planner
import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class KickTracksTest {
    private val dir = Files.createTempDirectory("kicks").toFile()

    /** A kick every half second from [first], at the 44.1 kHz most songs have. */
    private fun song(seconds: Int, first: Double): Tape {
        val x = FloatArray(seconds * 44_100)
        for (beat in 0 until seconds * 2) {
            val from = ((first + beat * 0.5) * 44_100).toInt()
            for (i in 0 until 8820) {
                val s = i / 44_100.0
                if (from + i < x.size) x[from + i] += (0.8 * sin(2 * PI * 50 * s) * exp(-s / 0.04)).toFloat()
            }
        }
        return Tape(x)
    }

    @Test
    fun theNextSongsLateKickIsFoundFromTheFiles() {
        val plan = ForkV2Planner.Plan().apply { style = "blend"; beatSec = 0.5; mixOutTrackTime = 100.0; mixInTrackTime = 20.0; durationSec = 16.0 }
        val kicks = KickTracks(dir, ::println)
        kicks.keep("a", song(130, 0.0)) {}
        assertNull(kicks.lock("a", "b", plan), "b isn't known yet")
        kicks.keep("b", song(50, 0.025)) {}
        val r = assertNotNull(KickTracks(dir, ::println).lock("a", "b", plan))
        println("KICKS $r, files of ${dir.listFiles()!!.map { it.length() }} bytes")
        assertNull(r.none, r.toString())
        assertTrue(abs(r.shift - 0.025) < 0.004, r.toString())
        dir.deleteRecursively()
    }
}
