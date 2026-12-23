/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.MixImport
import com.maxrave.domain.fork.MixLibrary
import com.maxrave.domain.fork.MixSong
import fork.automix.plan.ForkV2MixFile
import fork.automix.plan.ForkV2OverrideStore
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The saved transitions, kept in one JSON file, [store]; the planner reads them from [ForkV2OverrideStore]. */
class SavedMixes(private val store: File) : MixLibrary {
    private class Read(val file: ForkV2MixFile.Read, val plan: ForkV2MixFile.Plan)

    /** What could not be written yet; null while the file holds everything. */
    private var unsaved: String? = null

    init {
        ForkV2OverrideStore.install(load = { store.takeIf { it.isFile }?.readText() }, save = ::write)
    }

    override fun read(text: String): MixImport {
        val read = ForkV2MixFile.read(text)
        val plan = ForkV2MixFile.importPlan(read.mixes) { ForkV2OverrideStore.overrides.value[it] }
        val songs = read.mixes.flatMap { listOf(it.from, it.to) }.associateBy { it.videoId }
        return MixImport(
            refused = read.refused,
            new = plan.add.size,
            same = plan.same.size,
            changes = plan.replace.map { "${it.mix.from.label} > ${it.mix.to.label}: ${it.changes.joinToString()}" },
            notes = read.skipped.map { "Mix ${it.n} skipped: ${it.why}" } + read.notes,
            songs = (read.queue ?: ForkV2MixFile.mixQueue(read.mixes).mapNotNull(songs::get)).map { MixSong(it.videoId, it.title, it.artist) },
            name = read.name,
            file = Read(read, plan),
        )
    }

    override fun save(file: MixImport, replace: Boolean) {
        val plan = (file.file as Read).plan
        val mixes = plan.add + if (replace) plan.replace.map { it.mix } else emptyList()
        ForkV2OverrideStore.putAll(mixes.map { ForkV2OverrideStore.Put(it.from.videoId, it.to.videoId, it.override) })
        writeUnsaved()
    }

    override suspend fun export(names: suspend (videoId: String) -> Pair<String, String>?): String? {
        suspend fun song(id: String) = names(id).let { ForkV2MixFile.Song(id, it?.first, it?.second) }
        val mixes =
            ForkV2OverrideStore.overrides.value.mapNotNull { (key, override) ->
                val (from, to) = ForkV2OverrideStore.idsOf(key) ?: return@mapNotNull null
                ForkV2MixFile.Mix(song(from), song(to), ForkV2MixFile.forExport(override, null))
            }
        return if (ForkV2MixFile.writable(mixes) > 0) ForkV2MixFile.write(mixes) else null
    }

    /** [ForkV2OverrideStore] keeps a failed write to itself. This tries once more, and throws when it fails again. */
    @Synchronized
    private fun writeUnsaved() {
        unsaved?.let(::write)
    }

    /** Written beside the file and moved over it, so the old mixes are there until the new ones are. */
    @Synchronized
    private fun write(text: String) {
        unsaved = text
        store.absoluteFile.parentFile?.mkdirs()
        val part = File(store.path + ".part")
        part.writeText(text)
        Files.move(part.toPath(), store.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        unsaved = null
    }
}
