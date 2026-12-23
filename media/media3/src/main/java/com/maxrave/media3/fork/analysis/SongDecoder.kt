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
package com.maxrave.media3.fork.analysis

import android.content.Context
import android.os.HandlerThread
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.MediaSource
import com.maxrave.media3.fork.automix.DecodedInto
import com.maxrave.media3.fork.automix.SilentDecoder
import fork.analysis.PcmFile
import fork.analysis.PcmWriter
import fork.analysis.SongAnalyzer
import fork.analysis.SongTooLong
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Decodes a whole song to a file on a thread that gives way to everything else. */
@OptIn(UnstableApi::class)
internal class SongDecoder(private val context: Context, private val sources: MediaSource.Factory) {
    private val thread by lazy { HandlerThread("song-decoder", Process.THREAD_PRIORITY_BACKGROUND).apply { start() } }

    /** Null when the song can't be loaded or decoded. Throws [SongTooLong] as soon as that is known. */
    suspend fun decode(item: MediaItem, file: File): PcmFile? {
        val done = CompletableDeferred<Boolean>()
        val writer = PcmWriter(file, SongAnalyzer.LONGEST_SEC)
        val into =
            object : DecodedInto {
                override val full get() = writer.full

                override fun begin(songSecond: Double, rate: Int) = writer.begin(songSecond, rate)

                override fun push(stereo: FloatArray, frames: Int) {
                    try {
                        writer.push(stereo, frames)
                    } catch (e: IOException) {
                        done.completeExceptionally(e) // no room left on the phone
                    }
                    if (writer.full) done.complete(true)
                }

                override fun finish() {
                    done.complete(true)
                }
            }
        try {
            withContext(Dispatchers.Main) {
                val decoder = SilentDecoder(context, sources, item, into, 0.0, thread.looper)
                try {
                    while (!done.isCompleted && decoder.failed == null) {
                        if ((decoder.durationSec ?: 0.0) > SongAnalyzer.LONGEST_SEC) throw SongTooLong()
                        delay(100)
                    }
                    if (decoder.failed != null) done.complete(false)
                } finally {
                    withContext(NonCancellable) { decoder.release() }
                }
            }
            if (!done.await()) return null
            return writer.finish()
        } finally {
            writer.close()
        }
    }
}
