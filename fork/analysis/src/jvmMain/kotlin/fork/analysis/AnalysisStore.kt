/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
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
        val file = file(id).takeIf { it.isFile } ?: return null
        val a = runCatching { GZIPInputStream(file.inputStream()).bufferedReader().use { ForkV2Analysis.fromJsonText(it.readText()) } }.getOrNull()
        if (a == null || !current(a)) {
            file.delete()
            return null
        }
        file.setLastModified(System.currentTimeMillis())
        return a.also { recent[id] = it }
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
        if (all.size > ON_DISK) all.sortedBy { it.lastModified() }.take(all.size - ON_DISK).forEach { it.delete() }
    }

    private fun file(id: String) = File(dir, URLEncoder.encode(id, "UTF-8").replace("*", "%2A").takeLast(150) + TYPE)

    private companion object {
        const val TYPE = ".json.gz"
        const val IN_MEMORY = 12
        const val ON_DISK = 2000
        val VERSIONS = setOf(SongAnalyzer.VERSION, SongAnalyzer.VERSION + AppleTimes.VERSION)

        /** Before the new singing model: still good where Apple said who sings. */
        const val APPLE_BEFORE = "simp.1+apple3"

        fun current(a: ForkV2Analysis) =
            !endForgotten(a) &&
                (
                    a.analysisVersion in VERSIONS ||
                        (a.analysisVersion == APPLE_BEFORE && a.vocals.isNotEmpty() && a.vocals.all { it.fps == AppleTimes.VOICE_FPS })
                )

        /** Short songs with Apple's beats were once saved without a grid for their end; a new analysis with beats always has it. */
        private fun endForgotten(a: ForkV2Analysis) = a.durationSec <= SongAnalyzer.BEATS_SEC && a.headBeats != null && a.tailGrid == null
    }
}
