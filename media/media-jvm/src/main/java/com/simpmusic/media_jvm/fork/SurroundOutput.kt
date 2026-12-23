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

package com.simpmusic.media_jvm.fork

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Surround and Dolby passthrough", off by default: a 5.1 or 7.1 song goes to the system with all its
 * channels, and a Dolby or DTS stream goes out untouched for a receiver to decode. We render neither.
 *
 * mpv does both. When the output refuses the untouched stream, mpv decodes it and plays plain channels.
 */
object SurroundOutput {
    /** Read when a handle is created, so a change counts from the next song. */
    @Volatile
    var enabled = false

    /** mpv's `audio-channels`: the layouts offered to the output, the closest one wins. */
    const val LAYOUTS = "7.1,5.1,stereo"

    /** mpv's `audio-spdif`: the codecs a receiver can take undecoded. */
    const val PASSED_CODECS = "ac3,eac3,truehd,dts"

    private const val CLOSE_TIMEOUT_MS = 3_000L

    /** Closes the last passed-through song. It has the output to itself until this ends. */
    @Volatile
    internal var closing: Thread? = null

    /** Waits until a passed-through song has let go of the output, or the next song could not open it. */
    suspend fun awaitOutputFree() {
        val thread = closing ?: return
        withContext(Dispatchers.IO) { thread.join(CLOSE_TIMEOUT_MS) }
        closing = null
    }

    internal fun isPassed(codec: String?) = codec != null && codec in PASSED_CODECS.split(',')
}

/**
 * Whether one mpv handle passes its song through. Asked from the player thread and mpv's event thread.
 *
 * A passed-through song takes the whole output, so it must not open while another song plays: a handle
 * loaded ahead of time is held back until the player [claim]s it.
 */
internal class PassthroughState {
    enum class Decision { DECODE, PASS, HOLD_BACK }

    private var claimed = false

    @get:Synchronized
    var isHeldBack = false
        private set

    @get:Synchronized
    var isOn = false
        private set

    /** The player wants to hear this handle now. False when it was held back and has to be loaded again. */
    @Synchronized
    fun claim(): Boolean {
        claimed = !isHeldBack
        return claimed
    }

    /** The file is open and its [codec] known, the output is not open yet. At another speed the song is decoded. */
    @Synchronized
    fun onFileOpened(
        codec: String?,
        speed: Float,
    ): Decision =
        when {
            !SurroundOutput.isPassed(codec) || speed != 1f -> Decision.DECODE
            claimed -> Decision.PASS.also { isOn = true }
            else -> Decision.HOLD_BACK.also { isHeldBack = true }
        }

    /** The output opened with [format], mpv's name for it. True when it refused the stream and mpv now decodes it. */
    @Synchronized
    fun onOutputOpened(format: String?): Boolean {
        if (!isOn || format == null || format.startsWith("spdif")) return false
        isOn = false
        return true
    }
}
