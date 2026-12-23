package fork.analysis

import fork.analysis.apple.AppleTimes
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Json
import java.io.File
import java.net.URLEncoder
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
        if (a?.analysisVersion !in VERSIONS) {
            file.delete()
            return null
        }
        file.setLastModified(System.currentTimeMillis())
        return a?.also { recent[id] = it }
    }

    @Synchronized
    fun put(id: String, a: ForkV2Analysis) {
        dir.mkdirs()
        val part = File(dir, "part")
        GZIPOutputStream(part.outputStream()).bufferedWriter().use { it.write(ForkV2Json.write(a.toJson())) }
        val file = file(id)
        file.delete()
        if (part.renameTo(file)) recent[id] = a
        val all = dir.listFiles { f -> f.name.endsWith(TYPE) }.orEmpty()
        if (all.size > ON_DISK) all.sortedBy { it.lastModified() }.take(all.size - ON_DISK).forEach { it.delete() }
    }

    private fun file(id: String) = File(dir, URLEncoder.encode(id, "UTF-8").replace("*", "%2A").takeLast(150) + TYPE)

    private companion object {
        const val TYPE = ".json.gz"
        const val IN_MEMORY = 12
        const val ON_DISK = 2000
        val VERSIONS = setOf(SongAnalyzer.VERSION, SongAnalyzer.VERSION + AppleTimes.VERSION)
    }
}
