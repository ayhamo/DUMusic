/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.analysis.apple.AppleTimes
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Json
import java.io.File
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** The finished analyses, a small file for each song; the ones not used for the longest time go first. */
class AnalysisStore(private val dir: File) {
    private val recent =
        object : LinkedHashMap<String, ForkV2Analysis>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, ForkV2Analysis>) = size > IN_MEMORY
        }

    /** Reads a file the first time a song is asked for. */
    @Synchronized
    fun get(id: String): ForkV2Analysis? {
        recent[id]?.let { return it }
        return read(id)?.also { recent[id] = it }
    }

    /** The good files, as far as asked for. */
    private val good = HashSet<String>()

    /** Whether [get] would give one. Reads a file once at most, and keeps nothing of it: ask it of as many songs as you like. */
    @Synchronized
    fun isGood(id: String): Boolean = id in recent || file(id).name in good || read(id, whole = false) != null

    /** The files whose singing is to be looked for again, as far as asked for. */
    private val resung = HashSet<String>()

    /** An analysis of [id] that is still right but for who sings where; null when there is none. */
    @Synchronized
    fun withOldSinging(id: String): ForkV2Analysis? = file(id).takeIf { it.isFile }?.let { parsed(it) }?.takeIf(::isOld)

    private fun parsed(file: File, whole: Boolean = true): ForkV2Analysis? =
        runCatching {
            val text = GZIPInputStream(file.inputStream()).bufferedReader().use { it.readText() }
            if (whole) ForkV2Analysis.fromJsonText(text) else ForkV2Analysis.headerFromJsonText(text)
        }.getOrNull()

    /** Not [whole]: only to tell whether it is good, see [ForkV2Analysis.headerFromJsonText]. */
    private fun read(id: String, whole: Boolean = true): ForkV2Analysis? {
        val file = file(id).takeIf { it.isFile && it.name !in resung } ?: return null
        val a = parsed(file, whole)
        if (a == null || !current(a)) {
            good -= file.name // it can have a good header
            if (a != null && isOld(a)) resung += file.name else file.delete()
            return null
        }
        file.setLastModified(System.currentTimeMillis())
        good += file.name
        return a
    }

    @Synchronized
    fun put(id: String, a: ForkV2Analysis) {
        dir.mkdirs()
        val part = File(dir, "part")
        GZIPOutputStream(part.outputStream()).bufferedWriter().use { it.write(ForkV2Json.write(a.toJson())) }
        // throws when it can't be kept: the song would be analysed again and again otherwise
        Files.move(part.toPath(), file(id).toPath(), StandardCopyOption.REPLACE_EXISTING)
        recent[id] = a
        val all = dir.listFiles { f -> f.name.endsWith(TYPE) }.orEmpty()
        good += file(id).name
        resung -= file(id).name
        if (all.size > ON_DISK) {
            for (old in all.sortedBy { it.lastModified() }.take(all.size - ON_DISK)) {
                old.delete()
                good -= old.name
                resung -= old.name
            }
        }
    }

    private fun file(id: String) = File(dir, URLEncoder.encode(id, "UTF-8").replace("*", "%2A").takeLast(150) + TYPE)

    private companion object {
        const val TYPE = ".json.gz"
        const val IN_MEMORY = 12
        
        /** Room for the longest queue that can be analysed whole, and some more. */
        const val ON_DISK = 12_000
        val VERSIONS = setOf(SongAnalyzer.VERSION, SongAnalyzer.VERSION + AppleTimes.VERSION)

        /** Before the new singing model: still good where Apple said who sings. */
        const val APPLE_BEFORE = SongAnalyzer.SINGER_BEFORE + AppleTimes.VERSION

        fun current(a: ForkV2Analysis) =
            !endForgotten(a) &&
                (
                    a.analysisVersion in VERSIONS ||
                        (a.analysisVersion == APPLE_BEFORE && a.vocals.isNotEmpty() && a.vocals.all { it.fps == AppleTimes.VOICE_FPS })
                )

        fun isOld(a: ForkV2Analysis) = !current(a) && !endForgotten(a) && (a.analysisVersion == SongAnalyzer.SINGER_BEFORE || a.analysisVersion == APPLE_BEFORE)

        /** Short songs with Apple's beats were once saved without a grid for their end; a new analysis with beats always has it. */
        private fun endForgotten(a: ForkV2Analysis) = a.durationSec <= SongAnalyzer.BEATS_SEC && a.headBeats != null && a.tailGrid == null
    }
}
