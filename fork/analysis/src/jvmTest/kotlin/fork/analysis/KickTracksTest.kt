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
