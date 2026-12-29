/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.addons

import com.maxrave.logger.Logger
import com.simpmusic.media_jvm.mpv.MpvEndFileReason
import com.simpmusic.media_jvm.mpv.MpvEvent
import com.simpmusic.media_jvm.mpv.MpvEventEndFile
import com.simpmusic.media_jvm.mpv.MpvEventId
import com.simpmusic.media_jvm.mpv.MpvLibrary
import com.sun.jna.Pointer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.simpmusic.fork.addonplay.play.NotReached
import org.simpmusic.fork.addonplay.play.Sound
import org.simpmusic.fork.addonplay.play.SoundReader
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.fit.WindowFit
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext

/** Decodes a few seconds through an mpv of its own that writes to a file instead of a sound device. */
internal class PcSoundReader(private val relay: CopyRelay, private val youtubeUrl: suspend (videoId: String) -> String?) : SoundReader {
    init {
        // What a killed app left. A new one may be another running app's.
        File(System.getProperty("java.io.tmpdir").orEmpty())
            .listFiles { file -> file.name.startsWith(NAME) && file.name.endsWith(ENDING) && System.currentTimeMillis() - file.lastModified() > OLD_MS }
            ?.forEach { it.delete() }
    }

    override suspend fun youtube(
        videoId: String,
        fromSec: Double,
        seconds: Double,
    ): Sound? = youtubeUrl(videoId)?.let { read(it, fromSec, seconds) }

    override suspend fun copy(
        copy: AddonCopy,
        fromSec: Double,
        seconds: Double,
    ): Sound? {
        val notReached = AtomicBoolean()
        val sound = read(relay.link(copy) { notReached.set(true) }, fromSec, seconds)
        if (sound == null && notReached.get()) throw NotReached()
        return sound
    }

    internal suspend fun read(
        url: String,
        fromSec: Double,
        seconds: Double,
    ): Sound? =
        withContext(Dispatchers.IO) {
            val pcm = File.createTempFile(NAME, ENDING)
            try {
                decode(url, fromSec, seconds, pcm)?.takeIf { pcm.length() > 0 }?.let { seen ->
                    Sound(samples(pcm), codecOf(seen.codec), seen.seconds, seen.rate, bitsOf(seen.format), seen.channels)
                }
            } finally {
                pcm.delete()
            }
        }

    private class Seen(val codec: String?, val seconds: Double?, val rate: Int?, val format: String?, val channels: Int?)

    private suspend fun decode(
        url: String,
        fromSec: Double,
        seconds: Double,
        pcm: File,
    ): Seen? {
        val lib = MpvLibrary.INSTANCE ?: return null
        val mpv = lib.mpv_create() ?: return null
        try {
            val options =
                mapOf(
                    "terminal" to "no",
                    "vid" to "no",
                    "vo" to "null",
                    "ao" to "pcm",
                    "ao-pcm-file" to pcm.absolutePath,
                    "ao-pcm-waveheader" to "no",
                    "hr-seek" to "yes",
                    // Decoding is faster than playing: it could be over before the file's format was asked for.
                    "pause" to "yes",
                    "start" to number(fromSec),
                    "length" to number(seconds),
                    "af" to "lavfi=[aresample=${WindowFit.RATE},aformat=sample_fmts=flt:channel_layouts=mono]",
                )
            // Absent from builds without Lua, where it is off anyway.
            lib.mpv_set_option_string(mpv, "ytdl", "no")
            // Only a few seconds are wanted: without these mpv reads on through the whole file.
            lib.mpv_set_option_string(mpv, "demuxer-max-bytes", (2 * 1024 * 1024).toString())
            lib.mpv_set_option_string(mpv, "demuxer-max-back-bytes", "0")
            for ((name, value) in options) {
                if (lib.mpv_set_option_string(mpv, name, value) < 0) {
                    Logger.w(TAG, "mpv doesn't take $name")
                    return null
                }
            }
            if (lib.mpv_initialize(mpv) < 0) return null
            if (lib.mpv_command(mpv, arrayOf("loadfile", url, null)) < 0) return null
            var seen: Seen? = null
            val deadline = System.currentTimeMillis() + TIMEOUT_MS
            while (System.currentTimeMillis() < deadline) {
                coroutineContext.ensureActive()
                val event = MpvEvent(lib.mpv_wait_event(mpv, 0.25) ?: continue).apply { read() }
                if (event.event_id == MpvEventId.SHUTDOWN) return null
                if (event.event_id == MpvEventId.AUDIO_RECONFIG && seen == null) seen = seen(lib, mpv)?.also { goOn(lib, mpv) }
                if (event.event_id == MpvEventId.PLAYBACK_RESTART && seen == null) {
                    seen = seen(lib, mpv)
                    goOn(lib, mpv)
                }
                if (event.event_id == MpvEventId.END_FILE) {
                    val reason = event.data?.let { MpvEventEndFile(it).apply { read() }.reason }
                    return seen.takeIf { reason == MpvEndFileReason.EOF }
                }
            }
            Logger.w(TAG, "a part of a song took too long to read")
            return null
        } finally {
            lib.mpv_terminate_destroy(mpv)
        }
    }

    private fun goOn(
        lib: MpvLibrary,
        mpv: Pointer,
    ) {
        lib.mpv_set_property_string(mpv, "pause", "no")
    }

    private fun seen(
        lib: MpvLibrary,
        mpv: Pointer,
    ): Seen? {
        fun property(name: String): String? =
            lib.mpv_get_property_string(mpv, name)?.let { text ->
                try {
                    text.getString(0, "UTF-8")
                } finally {
                    lib.mpv_free(text)
                }
            }
        val rate = property("audio-params/samplerate")?.toIntOrNull() ?: return null
        return Seen(
            property("audio-codec-name"),
            property("duration")?.toDoubleOrNull(),
            rate,
            property("audio-params/format"),
            property("audio-params/channel-count")?.toIntOrNull(),
        )
    }

    private fun samples(pcm: File): FloatArray {
        val buffer = ByteBuffer.wrap(pcm.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(buffer.remaining()).also { buffer.get(it) }
    }

    private fun number(value: Double) = "%.6f".format(Locale.ROOT, value)

    private companion object {
        const val TAG = "Addons"
        const val TIMEOUT_MS = 30_000L
        const val NAME = "simpmusic-fit"
        const val ENDING = ".pcm"

        /** Well over what reading one takes. */
        const val OLD_MS = 10 * 60_000L

        fun codecOf(name: String?): String? =
            when {
                name == null -> null
                name.startsWith("pcm") -> "wav"
                name.startsWith("mp3") -> "mp3"
                name.startsWith("aac") -> "aac"
                else -> name
            }

        /** FFmpeg decodes 24-bit into 32-bit samples, so more than 16 is all this says. */
        fun bitsOf(format: String?): Int? = if (format?.startsWith("s16") == true) 16 else null
    }
}
