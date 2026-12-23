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

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.simpmusic.fork.spotify.Time
import org.simpmusic.fork.spotify.match.Certainty
import org.simpmusic.fork.spotify.match.SongKey
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.model.Listing
import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.model.YouTubeSong

/** How much one run does at most, so that a big library is spread over several runs. */
data class SyncLimits(val searches: Int = 60, val changes: Int = 200)

/** Brings one list on both services together: read, look up, plan, change. */
internal class ListSync(
    private val store: SyncStore,
    private val matcher: SongMatcher,
    private val finder: SpotifyFinder,
    private val time: Time,
    private val limits: SyncLimits,
) {
    suspend fun run(list: TwoSidedList, carryRemovals: Boolean, allowManyRemovals: Boolean = false): ListReport {
        val before = store.list(list.id) ?: ListRecord()
        val spotify = list.onSpotify() ?: return ListReport(list.id, untouched = Untouched.PartialListing)
        val youtube = list.onYouTube() ?: return ListReport(list.id, untouched = Untouched.PartialListing)
        problem(before, spotify, youtube)?.let { return ListReport(list.id, untouched = it) }

        val lookup = lookUp(before, spotify.items, youtube.items)
        val plan = ListMerge(
            SideList.spotify(spotify.items, lookup.onYouTube),
            SideList.youtube(youtube.items, lookup.onSpotify),
            time.now(),
            carryRemovals,
            if (allowManyRemovals) { _ -> Int.MAX_VALUE } else ListMerge::usualRemovalLimit,
        ).plan(before.links)
        val changes = Changes(list, before.copy(plan.links, lookup.notOnSpotify))
        changes.save()

        val additions = if (list.newestFirst) plan.additions.asReversed() else plan.additions
        val now = additions.take(limits.changes)
        Side.entries.forEach { side -> changes.add(side, now.filter { it.side == side }.map { it.link }) }
        plan.removals.forEach { changes.remove(it) }

        return ListReport(
            list = list.id,
            addedToSpotify = now.count { it.side == Side.Spotify },
            addedToYouTube = now.count { it.side == Side.YouTube },
            removedFromSpotify = plan.removals.count { it.side == Side.Spotify },
            removedFromYouTube = plan.removals.count { it.side == Side.YouTube },
            heldRemovals = plan.heldRemovals,
            notOnYouTube = plan.unmatched.getValue(Side.Spotify),
            notOnSpotify = plan.unmatched.getValue(Side.YouTube),
            unfinished = lookup.unfinished || additions.size > now.size,
        )
    }

    suspend fun preview(list: TwoSidedList): SyncPreview? {
        val spotify = list.onSpotify()?.takeIf { it.complete } ?: return null
        val youtube = list.onYouTube()?.takeIf { it.complete } ?: return null
        val left = SideList.spotify(spotify.items, sureMatches(spotify.items))
        val right = SideList.youtube(youtube.items, emptyMap())
        val plan = ListMerge(left, right, time.now(), carryRemovals = false).plan(emptyList())
        return SyncPreview(
            onBoth = plan.links.size,
            onlySpotify = plan.additions.size + plan.unmatched.getValue(Side.Spotify),
            onlyYouTube = plan.unmatched.getValue(Side.YouTube),
        )
    }

    private fun problem(record: ListRecord, spotify: Listing<SpotifySong>, youtube: Listing<YouTubeSong>): Untouched? {
        fun suddenlyEmpty(side: Side, items: List<Any>) = items.isEmpty() && record.links.any { it.on(side).state == Known.State.Here }
        return when {
            !spotify.complete || !youtube.complete -> Untouched.PartialListing
            suddenlyEmpty(Side.Spotify, spotify.items) || suddenlyEmpty(Side.YouTube, youtube.items) -> Untouched.SuspiciouslyEmpty
            else -> null
        }
    }

    private class Lookup(
        val onYouTube: Map<String, String>,
        val onSpotify: Map<String, String>,
        val notOnSpotify: Map<String, Long>,
        val unfinished: Boolean,
    )

    /** Searches for songs that only one list has. */
    private suspend fun lookUp(record: ListRecord, spotify: List<SpotifySong>, youtube: List<YouTubeSong>): Lookup {
        val uris = record.links.mapTo(HashSet()) { it.uri }
        val videoIds = record.links.mapTo(HashSet()) { it.videoId }
        val linkedKeys = record.links.flatMapTo(HashSet()) { it.keys }
        val spotifyKeys = spotify.mapTo(HashSet()) { SongKey.of(it) }
        val youtubeKeys = youtube.mapTo(HashSet()) { SongKey.of(it) }

        matcher.remember(spotify)
        val newOnSpotify = spotify.filter { it.uri !in uris }.map { SongKey.of(it) }.filter { it !in youtubeKeys && it !in linkedKeys }
        val searched = matcher.findDue(newOnSpotify, limits.searches)
        val sure = sureMatches(spotify)

        val matchedVideos = sure.values.toSet()
        val newOnYouTube = youtube.filter { song ->
            val key = SongKey.of(song)
            song.videoId !in videoIds && song.videoId !in matchedVideos && key !in spotifyKeys && key !in linkedKeys
        }
        val listed = youtube.mapTo(HashSet()) { it.videoId }
        val found = finder.find(newOnYouTube, record.notOnSpotify.filterKeys { it in listed }, limits.searches)
        return Lookup(sure, found.found, found.notOnSpotify, found.unfinished || searched == limits.searches)
    }

    private suspend fun sureMatches(songs: List<SpotifySong>): Map<String, String> = matcher.get(songs.map(SongKey::of)).values
        .filter { it.certainty == Certainty.Sure }
        .associate { it.key to it.song!!.videoId }

    /** Makes the changes, a few at a time, keeping the record a step ahead of or behind each so that a stop does no harm. */
    private inner class Changes(private val list: TwoSidedList, private var record: ListRecord) {
        suspend fun save() = store.save(list.id, record)

        suspend fun add(side: Side, links: List<SongLink>) = links.chunked(AT_ONCE).forEach { some ->
            mark(some, side, Known.State.Adding)
            withContext(NonCancellable) {
                list.add(side, some.map { it.id(side) })
                mark(some, side, Known.State.Added)
            }
        }

        private suspend fun mark(links: List<SongLink>, side: Side, state: Known.State) {
            record = links.fold(record) { at, link -> at.with(link.with(side, Known(state, time.now()))) }
            save()
        }

        /** Saved only once done: a removal that didn't happen is found again by the next run. */
        suspend fun remove(removal: Removal) = withContext(NonCancellable) {
            list.remove(removal.side, removal.ids)
            val removed = removal.link
                .with(removal.side, Known(Known.State.Removed, time.now()))
                .with(removal.side.other, Known(Known.State.Gone))
            record = record.with(removed)
            save()
        }
    }

    private companion object {
        const val AT_ONCE = 25
    }
}
