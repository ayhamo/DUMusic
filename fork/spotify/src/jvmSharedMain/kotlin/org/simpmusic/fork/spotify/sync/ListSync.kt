/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.sync

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.simpmusic.fork.spotify.Time
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.match.Certainty
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.match.keyToday
import org.simpmusic.fork.spotify.model.Listing
import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.model.YouTubeSong
import java.io.IOException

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
    /**
     * [allowed] are the [ListReport.held] the user agreed to, null when none were shown.
     * [goOn] is called before anything is changed, and throws when the user's choice or an account is another one by now.
     */
    suspend fun run(list: TwoSidedList, carryRemovals: Boolean, allowed: Set<String>? = null, goOn: suspend () -> Unit = {}): ListReport {
        val before = store.list(list.id) ?: ListRecord()
        val spotify = list.onSpotify() ?: return ListReport(list.id, untouched = Untouched.PartialListing)
        val youtube = list.onYouTube() ?: return ListReport(list.id, untouched = Untouched.PartialListing)
        problem(before, spotify, youtube)?.let { return ListReport(list.id, untouched = it) }

        val lookup = lookUp(before, spotify.items, youtube.items, list.newestFirst)
        val uncounted = setOfNotNull(Side.Spotify.takeUnless { spotify.counted }, Side.YouTube.takeUnless { youtube.counted })
        val plan = ListMerge(
            SideList.spotify(spotify.items, lookup.onYouTube),
            SideList.youtube(youtube.items, lookup.onSpotify),
            time.now(),
            carryRemovals,
            Doubts(uncounted, if (list.canRepeat) uncounted else emptySet()),
            confirmed = allowed?.intersect(before.held),
        ).plan(before.links)
        goOn()
        val changes = Changes(list, before.copy(plan.links, lookup.notOnSpotify, plan.held), goOn)
        changes.save()

        val additions = if (list.newestFirst) plan.additions.asReversed() else plan.additions
        val now = additions.take(limits.changes)
        val added = Side.entries.associateWith { side -> changes.add(side, now.filter { it.side == side }.map { it.link }) }
        plan.removals.forEach { changes.remove(it) }

        return ListReport(
            list = list.id,
            addedToSpotify = added.getValue(Side.Spotify),
            addedToYouTube = added.getValue(Side.YouTube),
            removedFromSpotify = plan.removals.count { it.side == Side.Spotify },
            removedFromYouTube = plan.removals.count { it.side == Side.YouTube },
            heldRemovals = plan.held.size,
            held = plan.held,
            notOnYouTube = plan.unmatched.getValue(Side.Spotify),
            notOnSpotify = plan.unmatched.getValue(Side.YouTube),
            unfinished = lookup.unfinished || additions.size > added.values.sum(),
            untouched = Untouched.PartialListing.takeIf { plan.notAdded > 0 && now.isEmpty() && plan.removals.isEmpty() && plan.held.isEmpty() },
        )
    }

    suspend fun preview(list: TwoSidedList): SyncPreview? {
        // Both at once, because the user waits for this.
        val (onSpotify, onYouTube) = coroutineScope {
            val first = async { list.onSpotify() }
            val second = async { list.onYouTube() }
            first.await() to second.await()
        }
        val spotify = onSpotify?.takeIf { it.complete } ?: return null
        val youtube = onYouTube?.takeIf { it.complete } ?: return null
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

    /** Searches for songs that only one list has, in the order they are added: what one run finds is added before what the next finds. */
    private suspend fun lookUp(record: ListRecord, spotify: List<SpotifySong>, youtube: List<YouTubeSong>, newestFirst: Boolean): Lookup {
        fun <T> List<T>.inOrder() = if (newestFirst) asReversed() else this
        val uris = record.links.mapTo(HashSet()) { it.uri }
        val videoIds = record.links.mapTo(HashSet()) { it.videoId }
        val linkedKeys = record.links.flatMapTo(HashSet()) { it.keys }
        val spotifyKeys = spotify.mapTo(HashSet()) { SideList.key(it) }
        val youtubeKeys = youtube.mapTo(HashSet()) { SideList.key(it) }

        matcher.remember(spotify)
        val newOnSpotify = spotify.filter { it.uri !in uris && it.durationMs > 0 }.map { SideList.key(it) }.filter { it !in youtubeKeys && it !in linkedKeys }
        val searched = matcher.findDue(newOnSpotify.inOrder(), limits.searches)
        val sure = sureMatches(spotify)

        val matchedVideos = sure.values.toSet()
        val newOnYouTube = youtube.filter { song ->
            val key = SideList.key(song)
            song.videoId !in videoIds && song.videoId !in matchedVideos && key !in spotifyKeys && key !in linkedKeys
        }
        val listed = youtube.mapTo(HashSet()) { it.videoId }
        val found = finder.find(newOnYouTube.inOrder(), record.notOnSpotify.filterKeys { it in listed }, limits.searches)
        return Lookup(sure, found.found, found.notOnSpotify, found.unfinished || searched == limits.searches)
    }

    /**
     * Spotify address to video id. What is written to an account needs more than a match by name: the length has to be
     * known and fit this very song, which can share its name with another, or the user has chosen.
     */
    private suspend fun sureMatches(songs: List<SpotifySong>): Map<String, String> {
        val matches = matcher.get(songs.map { SideList.key(it) })
        return songs.mapNotNull { song ->
            val match = matches[SideList.key(song)]?.takeIf { it.certainty == Certainty.Sure && it.keyToday() == it.key } ?: return@mapNotNull null
            val found = match.song ?: return@mapNotNull null
            if (match.chosenByUser || SideList.isNear(song.durationMs, found.durationMs)) song.uri to found.videoId else null
        }.toMap()
    }

    /** Makes the changes, a few at a time, keeping the record a step ahead of or behind each so that a stop does no harm. */
    private inner class Changes(private val list: TwoSidedList, private var record: ListRecord, private val goOn: suspend () -> Unit) {
        suspend fun save() = store.save(list.id, record)

        /**
         * New songs first, a few at once. Those that failed before go one by one, so that a song the service refuses
         * costs no other its place. Returns how many were added.
         */
        suspend fun add(side: Side, links: List<SongLink>): Int {
            val (again, fresh) = links.partition { it.on(side).tries > 0 }
            fresh.chunked(AT_ONCE).forEach { addNow(side, it) }
            var added = fresh.size
            var failedInARow = 0
            for (link in again.sortedBy { it.on(side).tries }) { // one that never works comes last
                try {
                    addNow(side, listOf(link))
                    added++
                    failedInARow = 0
                } catch (e: IOException) {
                    if (e.stopsRun || e is SpotifyException.Unavailable || ++failedInARow == MOST_FAILURES) throw e
                }
            }
            return added
        }

        private suspend fun addNow(side: Side, links: List<SongLink>) {
            goOn()
            mark(links, side) { it.copy(state = Known.State.Adding, atMs = time.now(), missingSinceMs = 0, tries = it.tries + 1) }
            withContext(NonCancellable) {
                try {
                    list.add(side, links.map { it.id(side) }, goOn)
                } catch (e: IOException) {
                    // Of several, nobody knows which one it was: each is then sent alone.
                    if (links.size == 1 && e.refusesSong) mark(links, side) { Known(Known.State.Adding, time.now(), tries = it.tries + 1, refusals = it.refusals + 1) }
                    throw e
                }
                mark(links, side) { Known(Known.State.Added, time.now()) }
            }
        }

        private suspend fun mark(links: List<SongLink>, side: Side, known: (Known) -> Known) {
            record = links.fold(record) { at, link -> at.with(link.with(side, known(link.on(side)))) }
            save()
        }

        /** Saved only once done: a removal that didn't happen is found again by the next run. */
        suspend fun remove(removal: Removal) {
            goOn()
            withContext(NonCancellable) { removeNow(removal) }
        }

        private suspend fun removeNow(removal: Removal) {
            list.remove(removal.side, removal.ids, goOn)
            val removed = removal.link
                .with(removal.side, Known(Known.State.Removed, time.now()))
                .with(removal.side.other, Known(Known.State.Gone))
            record = record.with(removed)
            save()
        }
    }

    /** The service answered, and it was about the song. */
    private val IOException.refusesSong: Boolean
        get() = this is SongRefused || this is SpotifyException.NotFound || this is SpotifyException.UnknownAnswer

    private companion object {
        const val AT_ONCE = 25

        /** After this many the service is likelier at fault than the songs. */
        const val MOST_FAILURES = 5
    }
}
