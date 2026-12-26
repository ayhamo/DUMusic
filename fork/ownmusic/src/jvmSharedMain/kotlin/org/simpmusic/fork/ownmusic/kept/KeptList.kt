/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic.kept

import kotlinx.serialization.Serializable
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong

/** A song, album or playlist the user wants on this device, as its source last gave it. */
@Serializable
data class KeptList(
    val key: SourceKey,
    val title: String,
    val subtitle: String = "",
    val cover: SourceKey? = null,
    val songs: List<SourceSong> = emptyList(),
    /** Songs of it the user took off this device one by one. */
    val without: Set<SourceKey> = emptySet(),
    /** When it was last compared with the source; 0 for not yet. */
    val syncedAtMs: Long = 0,
    /** The source doesn't have the list any more. What was kept stays until the user removes it. */
    val gone: Boolean = false,
) {
    val wanted: List<SourceSong> get() = songs.filter { it.key !in without }.distinctBy { it.key }
}

/** How far a [list] is. */
data class KeptProgress(val list: KeptList, val have: Int, val wanted: Int, val bytes: Long) {
    val whole: Boolean get() = list.syncedAtMs > 0 && have == wanted
}

/** Why nothing is being fetched although something is missing. */
enum class KeptWait { Network, Wifi, OfflineMode }

data class KeptState(
    val lists: List<KeptProgress> = emptyList(),
    /** Everything on the disk, a song in two lists counted once. */
    val bytes: Long = 0,
    val working: Boolean = false,
    val waiting: KeptWait? = null,
    /** What went wrong last, in words for the user. */
    val problem: String? = null,
) {
    val have: Int get() = lists.sumOf { it.have }
    val wanted: Int get() = lists.sumOf { it.wanted }
    val whole: Boolean get() = lists.all { it.whole }
}

/** `340 MB`, `1.2 GB` */
fun sizeText(bytes: Long): String {
    val mb = bytes / 1_000_000
    return if (mb < 1000) "$mb MB" else "${mb / 1000}.${mb % 1000 / 100} GB"
}
