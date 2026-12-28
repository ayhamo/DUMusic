/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import java.io.File
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Collections
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException

/** How loud a song's lows, mids and highs are, [FPS] times a second, each 0..255 of the song's own loudest. */
class SongBands internal constructor(internal val bytes: ByteArray) {
    val size = bytes.size / BANDS

    /** The loudest of [band] from column [from] to [to], both included. */
    fun loudest(band: Int, from: Int, to: Int): Float {
        var most = 0
        for (i in max(0, from)..min(size - 1, to)) most = max(most, bytes[i * BANDS + band].toInt() and 0xff)
        return most / 255f
    }

    companion object {
        const val FPS = 40
        const val LOW = 0
        const val MID = 1
        const val HIGH = 2
        private const val BANDS = 3
        private const val LOW_HZ = 200.0
        private const val HIGH_HZ = 2500.0

        /** The few columns above this share of all are cut off, so that one click doesn't make the rest small. */
        private const val WHOLE = 0.99

        /** At the song's own rate: [mono] averages samples to halve it, which takes 1.5 dB off 8 kHz. The mids are what the lows and highs leave. */
        fun of(song: SongAudio, wanted: StillWanted): SongBands {
            val lows = Biquad.lowPass(LOW_HZ, song.rate.toDouble())
            val highs = Biquad.highPass(HIGH_HZ, song.rate.toDouble())
            val columns = (song.seconds * FPS).toInt() + 1
            val peaks = FloatArray(columns * BANDS)
            var n = 0L
            song.mono(song.rate, 0.0, song.seconds, wanted) { sample ->
                val at = min(columns - 1L, n++ * FPS / song.rate).toInt() * BANDS
                val x = sample.toDouble()
                val low = lows.run(x)
                val high = highs.run(x)
                peaks[at + LOW] = max(peaks[at + LOW], abs(low).toFloat())
                peaks[at + MID] = max(peaks[at + MID], abs(x - low - high).toFloat())
                peaks[at + HIGH] = max(peaks[at + HIGH], abs(high).toFloat())
            }
            val loudest = FloatArray(columns) { max(peaks[it * BANDS], max(peaks[it * BANDS + 1], peaks[it * BANDS + 2])) }.sorted()
            val whole = max(loudest[((columns - 1) * WHOLE).toInt()], 1e-6f)
            return SongBands(ByteArray(peaks.size) { (min(1f, peaks[it] / whole) * 255).toInt().toByte() })
        }
    }
}

/** The [SongBands] of analysed songs, a small file each. */
class BandStore(private val dir: File, private val log: (String) -> Unit) {
    private val recent =
        object : LinkedHashMap<String, SongBands>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, SongBands>) = size > IN_MEMORY
        }
    private val failed = Collections.synchronizedSet(HashSet<String>())

    /** Whether [id] has none yet and may be tried. */
    fun missing(id: String): Boolean = id !in failed && synchronized(this) { id !in recent } && !file(id).isFile

    fun keep(id: String, song: SongAudio, wanted: StillWanted) {
        try {
            put(id, SongBands.of(song, wanted))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            gaveUp(id, e.toString()) // also too little memory or room
        }
    }

    /** Not to be tried again before the app starts anew. */
    fun gaveUp(id: String, why: String) {
        failed += id
        log("$id: no bands: $why")
    }

    @Synchronized
    fun get(id: String): SongBands? {
        recent[id]?.let { return it }
        val file = file(id).takeIf { it.isFile } ?: return null
        val bands = runCatching { GZIPInputStream(file.inputStream()).use { SongBands(it.readBytes()) } }.getOrNull()
        if (bands == null) {
            file.delete()
            return null
        }
        file.setLastModified(System.currentTimeMillis())
        return bands.also { recent[id] = it }
    }

    /** Lets go of what is held in memory; the files stay. */
    @Synchronized
    fun forget() = recent.clear()

    @Synchronized
    private fun put(id: String, bands: SongBands) {
        dir.mkdirs()
        val part = File(dir, "part")
        GZIPOutputStream(part.outputStream()).use { it.write(bands.bytes) }
        Files.move(part.toPath(), file(id).toPath(), StandardCopyOption.REPLACE_EXISTING)
        recent[id] = bands
        val all = dir.listFiles { f -> f.name.endsWith(TYPE) }.orEmpty()
        if (all.size > ON_DISK) all.sortedBy { it.lastModified() }.take(all.size - ON_DISK).forEach { it.delete() }
    }

    private fun file(id: String) = File(dir, URLEncoder.encode(id, "UTF-8").replace("*", "%2A").takeLast(150) + TYPE)

    private companion object {
        const val TYPE = ".bands.gz"
        const val IN_MEMORY = 12
        const val ON_DISK = 500
    }
}
