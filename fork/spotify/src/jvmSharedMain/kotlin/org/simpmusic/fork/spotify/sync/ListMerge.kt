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
package org.simpmusic.fork.spotify.sync

import org.simpmusic.fork.spotify.match.SongKey
import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.model.YouTubeSong

/** One side's list, with quick ways to find a song in it. */
internal class SideList(songs: List<Entry>) {
    /** [twin] is the id of the same song on the other side, where a search found it. */
    class Entry(val id: String, val key: String, val twin: String?, val addedAtMs: Long = 0)

    val entries: List<Entry> = songs.distinctBy { it.id }
    val byId: Map<String, Entry> = entries.associateBy { it.id }
    private val byKey = entries.groupBy { it.key }
    private val byTwin = entries.filter { it.twin != null }.groupBy { it.twin }

    /** Every entry that is this song, also as another release of it. */
    fun same(id: String, keys: Set<String>, twin: String): List<Entry> =
        (listOfNotNull(byId[id]) + keys.flatMap { byKey[it].orEmpty() } + byTwin[twin].orEmpty()).distinctBy { it.id }

    companion object {
        fun spotify(songs: List<SpotifySong>, onYouTube: Map<String, String>) = SideList(
            songs.map { song -> SongKey.of(song).let { Entry(song.uri, it, onYouTube[it], song.addedAtMs) } },
        )

        fun youtube(songs: List<YouTubeSong>, onSpotify: Map<String, String>) =
            SideList(songs.map { Entry(it.videoId, SongKey.of(it), onSpotify[it.videoId]) })
    }
}

/** A song to take away on [side]: [ids] are all its entries there. */
internal class Removal(val side: Side, val link: SongLink, val ids: List<String>)

internal class MergePlan(
    val links: List<SongLink>,
    /** Songs to add, in the lists' order. The missing side of each link says where. */
    val additions: List<Addition>,
    val removals: List<Removal>,
    /** Removals not made because there are suspiciously many. */
    val heldRemovals: Int,
    /** Songs on one side only that no search has found on the other. */
    val unmatched: Map<Side, Int>,
)

internal class Addition(val side: Side, val link: SongLink)

/**
 * Compares both lists with what was known after the last run and decides what to change. It asks nobody and changes
 * nothing. Both listings must be complete.
 *
 * - A song new on one side is added to the other, unless it is there already.
 * - A song the user took away on one side is not put back. With [carryRemovals] it is taken away on the other as well.
 * - What the sync did itself is known as such, so it never counts as the user's change.
 * - More than [removalLimit] removals at once are held back: a wrong listing is likelier than that.
 */
internal class ListMerge(
    private val spotify: SideList,
    private val youtube: SideList,
    private val nowMs: Long,
    private val carryRemovals: Boolean,
    private val removalLimit: (known: Int) -> Int = ::usualRemovalLimit,
) {
    private val used = mapOf(Side.Spotify to HashSet<String>(), Side.YouTube to HashSet<String>())
    private val links = ArrayList<SongLink>()
    private val additions = ArrayList<Addition>()
    private val removals = ArrayList<Removal>()

    fun plan(known: List<SongLink>): MergePlan {
        // Exact ids first, so that a twin can't be claimed by another link.
        known.forEach { link -> Side.entries.forEach { if (link.id(it) in list(it).byId) used.getValue(it) += link.id(it) } }
        known.forEach(::mergeKnown)
        val unmatched = Side.entries.associateWith(::mergeNew)
        val held = removals.size > removalLimit(known.count { it.spotify.state == Known.State.Here && it.youtube.state == Known.State.Here })
        return MergePlan(links, additions, if (held) emptyList() else removals, if (held) removals.size else 0, unmatched)
    }

    private fun list(side: Side) = if (side == Side.Spotify) spotify else youtube

    private fun entriesOf(link: SongLink, side: Side): List<SideList.Entry> {
        val all = list(side).same(link.id(side), link.keys, link.id(side.other))
        return all.filter { it.id == link.id(side) || it.id !in used.getValue(side) }
    }

    private fun mergeKnown(old: SongLink) {
        val entries = Side.entries.associateWith { side -> entriesOf(old, side).also { found -> used.getValue(side) += found.map { it.id } } }
        var link = old
        Side.entries.forEach { side -> // the service may have filed the song under another id
            val found = entries.getValue(side)
            if (found.isNotEmpty() && found.none { it.id == link.id(side) }) {
                link = if (side == Side.Spotify) link.copy(uri = found.first().id) else link.copy(videoId = found.first().id)
            }
        }
        val seen = Side.entries.associateWith { link.on(it).seen(entries.getValue(it).isNotEmpty(), nowMs) }
        val addedAt = entries.getValue(Side.Spotify).maxOfOrNull { it.addedAtMs } ?: 0
        val likedAgain = addedAt > link.spotifyAddedAtMs && link.youtube.state == Known.State.Gone
        val current = seen.entries.fold(link) { at, (side, how) ->
            if (how == Seen.Present) at.with(side, Known(Known.State.Here, at.on(side).atMs)) else at
        }.copy(spotifyAddedAtMs = maxOf(addedAt, link.spotifyAddedAtMs))

        val listedOn = Side.entries.filter { seen.getValue(it).listed }
        when {
            // The lists may be older than the sync's last change: decide next time, from the same knowledge.
            Seen.TooEarly in seen.values -> links += current.copy(spotifyAddedAtMs = link.spotifyAddedAtMs)
            listedOn.size == 2 -> links += Side.entries.fold(current) { at, side ->
                if (seen.getValue(side) == Seen.Back) at.with(side, Known(Known.State.Here)) else at
            }
            listedOn.size == 1 -> mergeOneSided(link, current, listedOn.single(), seen, likedAgain, entries.getValue(listedOn.single()))
            // Gone on both sides: forgotten, so adding it anywhere counts as new.
        }
    }

    private fun mergeOneSided(
        link: SongLink,
        current: SongLink,
        side: Side,
        seen: Map<Side, Seen>,
        likedAgain: Boolean,
        entries: List<SideList.Entry>,
    ) {
        val missing = side.other
        val addAgain = seen.getValue(side) == Seen.Back || seen.getValue(missing) == Seen.NotAdded || (missing == Side.YouTube && likedAgain)
        val takenAway = seen.getValue(missing) == Seen.TakenAway
        when {
            addAgain -> {
                links += link // unchanged until the addition starts, so a run that ends before it decides the same again
                additions += Addition(missing, current.with(side, Known(Known.State.Here)))
            }
            takenAway && carryRemovals -> {
                links += link
                removals += Removal(side, current, entries.map { it.id })
            }
            else -> links += current.with(missing, Known(Known.State.Gone))
        }
    }

    /** Songs [from] has that no link covers. Returns how many have no known twin. */
    private fun mergeNew(from: Side): Int {
        val to = from.other
        var unmatched = 0
        val started = HashSet<String>()
        for (entry in list(from).entries) {
            if (entry.id in used.getValue(from)) continue
            val there = list(to).same(entry.twin.orEmpty(), setOf(entry.key), entry.id).filter { it.id !in used.getValue(to) }
            val twin = there.firstOrNull()?.id ?: entry.twin
            if (twin == null) {
                unmatched++
                continue
            }
            // Another release of a song already dealt with, just now or by a link.
            if (there.isEmpty() && (twin in used.getValue(to) || !started.add(twin))) continue
            used.getValue(from) += entry.id
            used.getValue(to) += there.map { it.id }
            val link = SongLink(
                uri = if (from == Side.Spotify) entry.id else twin,
                videoId = if (from == Side.Spotify) twin else entry.id,
                keys = (there.map { it.key } + entry.key).toSet(),
                spotify = Known(Known.State.Here),
                youtube = Known(Known.State.Here),
                spotifyAddedAtMs = maxOf(entry.addedAtMs, there.maxOfOrNull { it.addedAtMs } ?: 0),
            )
            if (there.isEmpty()) additions += Addition(to, link) else links += link
        }
        return unmatched
    }

    companion object {
        fun usualRemovalLimit(known: Int): Int = maxOf(5, known / 5)
    }
}
