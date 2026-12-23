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

import org.simpmusic.fork.spotify.match.MatchJudge
import org.simpmusic.fork.spotify.match.SongKey
import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.model.YouTubeSong
import kotlin.math.abs

/** One side's list, with quick ways to find a song in it. */
internal class SideList(songs: List<Entry>) {
    /** [twin] is the id of the same song on the other side, where a search found it. [lengthMs] 0: not known. */
    class Entry(val id: String, val key: String, val twin: String?, val addedAtMs: Long = 0, val lengthMs: Long = 0)

    val entries: List<Entry> = songs.distinctBy { it.id }
    val byId: Map<String, Entry> = entries.associateBy { it.id }
    private val byKey = entries.groupBy { it.key }
    private val byKeyWithoutNotes = entries.groupBy { SongKey.withoutNotes(it.key) }
    private val byTwin = entries.filter { it.twin != null }.groupBy { it.twin }
    private val nameless = entries.filter { it.key == it.id }

    /** Every entry that is this song, also as another release of it. The same name with another length is another song. */
    fun same(id: String, keys: Set<String>, twin: String, lengthMs: Long): List<Entry> {
        val named = keys.flatMap { byKey[it].orEmpty() }.filter { it.lengthMs <= 0 || lengthMs <= 0 || isNear(it.lengthMs, lengthMs) }
        return (listOfNotNull(byId[id]) + named + byTwin[twin].orEmpty()).distinctBy { it.id }
    }

    fun ofName(key: String): List<Entry> = byKey[key].orEmpty()

    /** Entries that could be this song under another id: nearly its name, or no name at all. */
    fun maybe(keys: Set<String>): List<Entry> =
        keys.mapTo(HashSet(), SongKey::withoutNotes).flatMap { byKeyWithoutNotes[it].orEmpty() } + nameless

    companion object {
        /** [onYouTube]: Spotify address to video id. */
        fun spotify(songs: List<SpotifySong>, onYouTube: Map<String, String>) =
            SideList(songs.map { Entry(it.uri, key(it), onYouTube[it.uri], it.addedAtMs, it.durationMs) })

        fun youtube(songs: List<YouTubeSong>, onSpotify: Map<String, String>) =
            SideList(songs.map { Entry(it.videoId, key(it), onSpotify[it.videoId], lengthMs = it.durationMs) })

        /** A song without a name is only known by its id. */
        fun key(song: SpotifySong): String = if (song.title.isBlank()) song.uri else SongKey.of(song)

        fun key(song: YouTubeSong): String = if (song.title.isBlank()) song.videoId else SongKey.of(song)

        /** Both lengths are known and fit. */
        fun isNear(aMs: Long, bMs: Long): Boolean = aMs > 0 && bMs > 0 && abs(aMs - bMs) <= MatchJudge.SAME_LENGTH_MS
    }
}

/** A song to take away on [side]: [ids] are all its entries there. */
internal class Removal(val side: Side, val link: SongLink, val ids: List<String>) {
    /** The same in the next run, for what the user confirms. */
    val id: String get() = "$side|${link.uri}|${link.videoId}"
}

internal class MergePlan(
    val links: List<SongLink>,
    /** Songs to add, in the lists' order. The missing side of each link says where. */
    val additions: List<Addition>,
    val removals: List<Removal>,
    /** The [Removal.id] of those not made because there are suspiciously many. */
    val held: Set<String>,
    /** Songs on one side only that no search has found on the other. */
    val unmatched: Map<Side, Int>,
    /** Songs not added because the other list may have them already. */
    val notAdded: Int,
)

internal class Addition(val side: Side, val link: SongLink)

/** The sides whose list may lack songs, because a row or the count of songs is in doubt. */
internal class Doubts(
    /** What isn't listed there may be there all the same: the user didn't take it away, and it isn't added again. */
    val listing: Set<Side> = emptySet(),
    /** Of those, where not even a new song is added, because it could end up there twice. */
    val adding: Set<Side> = emptySet(),
)

/**
 * Compares both lists with what was known after the last run and decides what to change. It asks nobody and changes
 * nothing. Both listings must be complete.
 *
 * - A song new on one side is added to the other, unless it is there already.
 * - A song the user took away on one side is not put back. With [carryRemovals] it is taken away on the other as well,
 *   once a second run misses it too.
 * - What the sync did itself is known as such, so it never counts as the user's change.
 * - More than [removalLimit] removals at once are held back: a wrong listing is likelier than that. [confirmed] are the
 *   ones the user then agreed to; with it nothing else is taken away.
 * - In doubt nothing is taken away and nothing added.
 */
internal class ListMerge(
    private val spotify: SideList,
    private val youtube: SideList,
    private val nowMs: Long,
    private val carryRemovals: Boolean,
    private val doubts: Doubts = Doubts(),
    private val confirmed: Set<String>? = null,
    private val removalLimit: (known: Int) -> Int = ::usualRemovalLimit,
) {
    private val used = mapOf(Side.Spotify to HashSet<String>(), Side.YouTube to HashSet<String>())
    private val links = ArrayList<SongLink>()
    private val additions = ArrayList<Addition>()
    private val removals = ArrayList<Removal>()
    private var notAdded = 0

    fun plan(known: List<SongLink>): MergePlan {
        // Exact ids first, so that a twin can't be claimed by another link.
        known.forEach { link -> Side.entries.forEach { if (link.id(it) in list(it).byId) used.getValue(it) += link.id(it) } }
        known.forEach(::mergeKnown)
        val unmatched = Side.entries.associateWith(::mergeNew)
        val limit = removalLimit(known.count { it.spotify.state == Known.State.Here && it.youtube.state == Known.State.Here })
        val now: List<Removal> = when {
            confirmed != null -> removals.filter { it.id in confirmed }
            removals.size > limit -> emptyList()
            else -> removals
        }
        val left = removals - now.toSet()
        return MergePlan(links, additions, now, if (left.size > limit) left.mapTo(HashSet()) { it.id } else emptySet(), unmatched, notAdded)
    }

    private fun list(side: Side) = if (side == Side.Spotify) spotify else youtube

    private fun List<SideList.Entry>.unused(side: Side) = filter { it.id !in used.getValue(side) }

    private fun entriesOf(link: SongLink, side: Side): List<SideList.Entry> {
        val all = list(side).same(link.id(side), link.keys, link.id(side.other), link.lengthMs(side))
        return all.filter { it.id == link.id(side) || it.id !in used.getValue(side) }
    }

    /** With the keys and lengths its own entries have now. A key saved before keys said more is replaced. */
    private fun SongLink.refreshed(): SongLink {
        val own = Side.entries.mapNotNull { side -> list(side).byId[id(side)]?.let { side to it } }
        val outdated = own.filter { (_, entry) -> entry.key !in keys }.map { (_, entry) -> SongKey.withoutNotes(entry.key) }.toSet()
        val lengths = own.fold(this) { link, (side, entry) -> link.withLength(side, entry.lengthMs) }
        return lengths.copy(keys = keys - outdated + own.map { (_, entry) -> entry.key })
    }

    private fun mergeKnown(saved: SongLink) {
        val old = saved.refreshed()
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
        val inDoubt = Side.entries.any { side ->
            entries.getValue(side).isEmpty() && (side in doubts.listing || (listedOn.isNotEmpty() && list(side).maybe(link.keys).unused(side).isNotEmpty()))
        }
        when {
            // The lists may be older than the sync's last change, or lack songs: decide next time, from the same knowledge.
            inDoubt || Seen.TooEarly in seen.values -> links += current.copy(spotifyAddedAtMs = link.spotifyAddedAtMs)
            listedOn.size == 2 -> links += Side.entries.fold(current) { at, side ->
                if (seen.getValue(side) == Seen.Back) at.with(side, Known(Known.State.Here)) else at
            }
            listedOn.size == 1 -> {
                val side = listedOn.single()
                // Only what is surely this song is taken away: its own entry, and others of the same length.
                val sure = entries.getValue(side).filter { it.id == saved.id(side) || SideList.isNear(it.lengthMs, link.lengthMs(side)) }
                val removable = sure.map { it.id }.takeIf { it.size == entries.getValue(side).size }
                mergeOneSided(link, current, side, seen, likedAgain, removable)
            }
            // Gone on both sides: forgotten, so adding it anywhere counts as new.
        }
    }

    /** [removable]: the song's entries on [side], or null when one of them may be another song. */
    private fun mergeOneSided(
        link: SongLink,
        current: SongLink,
        side: Side,
        seen: Map<Side, Seen>,
        likedAgain: Boolean,
        removable: List<String>?,
    ) {
        val missing = side.other
        val before = link.on(missing)
        val refused = seen.getValue(missing) == Seen.NotAdded && before.tries >= Known.MOST_TRIES
        val addAgain = seen.getValue(side) == Seen.Back || seen.getValue(missing) == Seen.NotAdded || (missing == Side.YouTube && likedAgain)
        val takenAway = seen.getValue(missing) == Seen.TakenAway
        when {
            addAgain && !refused -> {
                links += link // unchanged until the addition starts, so a run that ends before it decides the same again
                additions += Addition(missing, current.with(side, Known(Known.State.Here)))
            }
            takenAway && carryRemovals -> {
                val since = before.missingSinceMs.takeIf { it > 0 } ?: nowMs
                links += current.with(missing, before.copy(missingSinceMs = since))
                if (nowMs - since >= Known.SETTLING_MS && removable != null) removals += Removal(side, current, removable)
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
            val there = list(to).same(entry.twin.orEmpty(), setOf(entry.key), entry.id, entry.lengthMs).unused(to)
            val twin = there.firstOrNull()?.id ?: entry.twin
            // One of the same name but another length is neither surely this song nor surely another.
            if (twin == null || (there.isEmpty() && list(to).ofName(entry.key).unused(to).isNotEmpty())) {
                unmatched++
                continue
            }
            // Another release of a song already dealt with, just now or by a link.
            if (there.isEmpty() && (twin in used.getValue(to) || !started.add(twin))) continue
            if (there.isEmpty() && to in doubts.adding) {
                notAdded++
                continue
            }
            used.getValue(from) += entry.id
            used.getValue(to) += there.map { it.id }
            val link = SongLink(
                uri = if (from == Side.Spotify) entry.id else twin,
                videoId = if (from == Side.Spotify) twin else entry.id,
                keys = (there.map { it.key } + entry.key).toSet(),
                spotify = Known(Known.State.Here),
                youtube = Known(Known.State.Here),
                spotifyAddedAtMs = maxOf(entry.addedAtMs, there.maxOfOrNull { it.addedAtMs } ?: 0),
            ).withLength(from, entry.lengthMs).withLength(to, there.firstOrNull()?.lengthMs ?: 0)
            if (there.isEmpty()) additions += Addition(to, link) else links += link
        }
        return unmatched
    }

    companion object {
        /** A fifth of the list, but never more than 25 without asking. */
        fun usualRemovalLimit(known: Int): Int = (known / 5).coerceIn(5, 25)
    }
}
