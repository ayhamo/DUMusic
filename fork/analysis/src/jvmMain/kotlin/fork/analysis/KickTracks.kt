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

import fork.automix.plan.ForkV2KickLock
import fork.automix.plan.ForkV2Planner
import java.io.File
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.CancellationException

/**
 * When each song's kicks come, measured while it is decoded for its analysis, so that a mix can put the two songs' kicks
 * together to the ms. A song without its file here is mixed on its beats alone.
 */
class KickTracks(private val dir: File, private val log: (String) -> Unit) {
    private val recent =
        object : LinkedHashMap<String, ByteArray>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, ByteArray>) = size > IN_MEMORY
        }

    fun keep(id: String, song: SongAudio, wanted: StillWanted) {
        try {
            val mono = FloatArray((song.seconds * RATE).toInt())
            var n = 0
            song.mono(RATE, 0.0, song.seconds, wanted) { if (n < mono.size) mono[n++] = it }
            put(id, ForkV2KickLock.keptOnsets(mono, RATE.toDouble(), wanted))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            log("$id: no kicks: $e") // also too little memory or room
        }
    }

    /** How far to move the next song so that the kicks fall together; null when that isn't known. Never throws. */
    fun lock(fromId: String, toId: String, plan: ForkV2Planner.Plan): ForkV2KickLock.Result? =
        runCatching { get(fromId)?.let { from -> get(toId)?.let { to -> ForkV2KickLock.kickLock(plan, from, to) } } }.getOrNull()

    @Synchronized
    private fun get(id: String): ByteArray? {
        recent[id]?.let { return it }
        val file = file(id).takeIf { it.isFile } ?: return null
        val kicks = GZIPInputStream(file.inputStream()).use { it.readBytes() }
        file.setLastModified(System.currentTimeMillis())
        recent[id] = kicks
        return kicks
    }

    @Synchronized
    private fun put(id: String, kicks: ByteArray) {
        recent[id] = kicks
        dir.mkdirs()
        val part = File(dir, "part")
        GZIPOutputStream(part.outputStream()).use { it.write(kicks) }
        Files.move(part.toPath(), file(id).toPath(), StandardCopyOption.REPLACE_EXISTING)
        val all = dir.listFiles { f -> f.name.endsWith(TYPE) }.orEmpty()
        if (all.size > ON_DISK) all.sortedBy { it.lastModified() }.take(all.size - ON_DISK).forEach { it.delete() }
    }

    private fun file(id: String) = File(dir, URLEncoder.encode(id, "UTF-8").replace("*", "%2A").takeLast(150) + TYPE)

    private companion object {
        const val TYPE = ".kicks.gz"
        const val RATE = 3000
        const val IN_MEMORY = 12

        /** Fewer than the analyses: a song's kicks take more room. */
        const val ON_DISK = 300
    }
}
