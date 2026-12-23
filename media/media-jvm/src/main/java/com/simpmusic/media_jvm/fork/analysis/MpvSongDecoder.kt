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
package com.simpmusic.media_jvm.fork.analysis

import com.maxrave.logger.Logger
import com.simpmusic.media_jvm.mpv.MpvEndFileReason
import com.simpmusic.media_jvm.mpv.MpvEvent
import com.simpmusic.media_jvm.mpv.MpvEventEndFile
import com.simpmusic.media_jvm.mpv.MpvEventId
import com.simpmusic.media_jvm.mpv.MpvLibrary
import com.simpmusic.media_jvm.mpv.StreamRelay
import fork.analysis.PcmFile
import fork.analysis.SongAnalyzer
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Decodes a whole song to a file with a silent mpv, the way MpvWaveformReader does, but in full quality. */
internal object MpvSongDecoder {
    const val RATE = 44_100
    private const val TAG = "SongDecoder"
    private const val TIMEOUT_MS = 180_000L

    /** Null when mpv can't open or decode [url]. The file's first sample is the song's second 0. */
    suspend fun decode(url: String, into: File): PcmFile? =
        withContext(Dispatchers.IO) {
            into.delete()
            var done = false
            try {
                done = run(url, into) && into.length() >= 4
            } finally {
                if (!done) into.delete()
            }
            if (done) PcmFile(into, RATE) else null
        }

    private suspend fun run(url: String, into: File): Boolean {
        val lib = MpvLibrary.INSTANCE ?: return false
        val ctx = lib.mpv_create() ?: return false
        try {
            lib.mpv_set_option_string(ctx, "ytdl", "no") // unknown to builds without lua
            val options =
                listOf(
                    "terminal" to "no",
                    "vid" to "no",
                    "vo" to "null",
                    "ao" to "pcm",
                    "ao-pcm-file" to into.absolutePath,
                    "ao-pcm-waveheader" to "no",
                    "stream-lavf-o" to "reconnect=1,reconnect_streamed=1,reconnect_delay_max=30",
                    "end" to "${SongAnalyzer.LONGEST_SEC + 1}",
                    // first_pts: silence, or a cut, up to second 0, so a sample's place in the file is its time
                    "af" to "lavfi=[aresample=$RATE:first_pts=0,aformat=sample_fmts=s16:channel_layouts=stereo]",
                )
            for ((name, value) in options) {
                val rc = lib.mpv_set_option_string(ctx, name, value)
                if (rc < 0) {
                    Logger.w(TAG, "mpv refused $name: ${lib.mpv_error_string(rc)}")
                    return false
                }
            }
            if (lib.mpv_initialize(ctx) < 0) return false
            if (lib.mpv_command(ctx, arrayOf("loadfile", StreamRelay.wrap(url), null)) < 0) return false
            val deadline = System.currentTimeMillis() + TIMEOUT_MS
            while (System.currentTimeMillis() < deadline) {
                currentCoroutineContext().ensureActive()
                val event = MpvEvent(lib.mpv_wait_event(ctx, 0.25) ?: continue).apply { read() }
                when (event.event_id) {
                    MpvEventId.END_FILE -> {
                        val end = event.data?.let { MpvEventEndFile(it).apply { read() } }
                        if (end?.reason == MpvEndFileReason.EOF) return true
                        Logger.w(TAG, "stopped early: reason ${end?.reason}, ${end?.error?.let { lib.mpv_error_string(it) }}")
                        return false
                    }
                    MpvEventId.SHUTDOWN -> return false
                }
            }
            Logger.w(TAG, "gave up after ${TIMEOUT_MS / 1000} s")
            return false
        } finally {
            lib.mpv_terminate_destroy(ctx)
        }
    }
}
