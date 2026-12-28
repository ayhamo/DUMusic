/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.MixImport
import com.maxrave.domain.fork.MixLibrary
import com.maxrave.domain.fork.MixSong
import com.maxrave.domain.fork.SongPair
import fork.automix.plan.ForkV2MixFile
import fork.automix.plan.ForkV2OverrideStore
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The saved transitions, kept in one JSON file, [store]; the planner reads them from [ForkV2OverrideStore]. */
class SavedMixes(
    private val store: File,
    /** The tempo of a song's end; null while it isn't known. */
    private val tempoAtEnd: (id: String) -> Double? = { null },
) : MixLibrary {
    /** [compared]: the saved mixes could be read then, so [plan] knows which of them the file changes. */
    private class Read(val plan: ForkV2MixFile.Plan, val compared: Boolean)

    init {
        ForkV2OverrideStore.install(load = { if (store.exists()) store.readText() else null }, save = ::write)
    }

    override fun read(text: String): MixImport {
        val compared = ForkV2OverrideStore.canSave() // the saved mixes, to compare with, may be readable by now
        val read = ForkV2MixFile.read(text)
        val plan = ForkV2MixFile.importPlan(read.mixes) { ForkV2OverrideStore.overrides.value[it] }
        val songs = read.mixes.flatMap { listOf(it.from, it.to) }.associateBy { it.videoId }
        return MixImport(
            refused = read.refused,
            new = plan.add.size,
            same = plan.same.size,
            changes = plan.replace.map { "${it.mix.from.label} > ${it.mix.to.label}: ${it.changes.joinToString()}" },
            notes = read.skipped.map { "Mix ${it.n} skipped: ${it.why}" } + read.notes + (plan.add + plan.replace.map { it.mix }).mapNotNull(::beatsNote),
            songs = (read.queue ?: ForkV2MixFile.mixQueue(read.mixes).mapNotNull(songs::get)).map { MixSong(it.videoId, it.title, it.artist) },
            name = read.name,
            file = Read(plan, compared),
        )
    }

    /** What to say of a mix whose beats may be another app's. */
    private fun beatsNote(mix: ForkV2MixFile.Mix): String? =
        ForkV2MixFile.foldNote(mix.override, tempoAtEnd(mix.from.videoId))?.let { "${mix.from.label} > ${mix.to.label}: $it" }

    override fun save(file: MixImport, replace: Boolean) {
        val read = file.file as Read
        // else [read] compared the file with nothing, and mixes would be replaced unasked, even if they can be read by now
        check(read.compared && ForkV2OverrideStore.canSave()) { ForkV2OverrideStore.CANNOT_READ }
        val plan = read.plan
        val mixes = plan.add + if (replace) plan.replace.map { it.mix } else emptyList()
        if (replace) for (it in plan.replace) SongPair(it.mix.from.videoId, it.mix.to.videoId).let { pair -> EditUndo.replaced(pair, ForkV2OverrideStore.get(pair.from, pair.to)) }
        ForkV2OverrideStore.putAll(mixes.map { ForkV2OverrideStore.Put(it.from.videoId, it.to.videoId, it.override) })
        check(ForkV2OverrideStore.saveAgain()) { "The mixes can't be written" }
    }

    override suspend fun export(pair: SongPair?, names: suspend (videoId: String) -> Pair<String, String>?): String? {
        check(ForkV2OverrideStore.canSave()) { ForkV2OverrideStore.CANNOT_READ }
        suspend fun song(id: String) = names(id).let { ForkV2MixFile.Song(id, it?.first, it?.second) }
        val mixes =
            ForkV2OverrideStore.overrides.value.mapNotNull { (key, override) ->
                val (from, to) = ForkV2OverrideStore.idsOf(key) ?: return@mapNotNull null
                if (pair != null && pair != SongPair(from, to)) return@mapNotNull null
                ForkV2MixFile.Mix(song(from), song(to), ForkV2MixFile.forExport(override, null))
            }
        return if (ForkV2MixFile.writable(mixes) > 0) ForkV2MixFile.write(mixes) else null
    }

    /** Written beside the file and moved over it, so the old mixes are there until the new ones are. */
    @Synchronized
    private fun write(text: String) {
        store.absoluteFile.parentFile?.mkdirs()
        val part = File(store.path + ".part")
        part.writeText(text)
        Files.move(part.toPath(), store.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
