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
package org.simpmusic.fork.spotify

/** A clock that only moves when told to, or when something waits. */
class TestTime(var nowMs: Long = 1_800_000_000_000L) {
    val waits = ArrayList<Long>()
    val time = Time(now = { nowMs }, pause = { waits += it; nowMs += it })
}

class TestScheduler : JobScheduler {
    val planned = HashMap<SpotifyJob, Long>()

    override fun runAt(job: SpotifyJob, timeMs: Long) {
        planned[job] = timeMs
    }

    override fun cancel(job: SpotifyJob) {
        planned -= job
    }
}
