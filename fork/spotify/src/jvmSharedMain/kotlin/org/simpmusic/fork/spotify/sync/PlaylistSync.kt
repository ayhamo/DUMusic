/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.sync

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.simpmusic.fork.spotify.Time
import org.simpmusic.fork.spotify.developer.DeveloperApi
import org.simpmusic.fork.spotify.model.SpotifyPlaylist

/**
 * Pairs the user's playlists on both services, makes missing twins, carries names over, and syncs the songs of each pair.
 *
 * It never deletes a playlist. When the user deletes one of a pair, the pair ends and the other playlist stays.
 */
internal class PlaylistSync(
    private val spotify: DeveloperApi,
    private val youtube: YouTubeAccount,
    private val store: SyncStore,
    private val songs: ListSync,
    private val time: Time,
) {
    /** By id, the names. [uncounted]: the sides with a playlist that couldn't be read, or whose name didn't come. */
    private class Lists(
        val spotify: Map<String, String>,
        val youtube: Map<String, String>,
        val ownOnSpotify: Set<String>,
        val uncounted: Set<Side>,
    ) {
        fun names(side: Side) = if (side == Side.Spotify) spotify else youtube
    }

    /** How a run goes about each pair. [goOn] as in [ListSync.run]. */
    private class Ways(val carryRemovals: Boolean, val allowed: Set<String>?, val goOn: suspend () -> Unit)

    suspend fun run(
        choice: PlaylistChoice,
        userId: String,
        carryRemovals: Boolean,
        allowed: Map<String, Set<String>>,
        goOn: suspend () -> Unit = {},
    ): List<ListReport> {
        val onSpotify = spotify.playlists()
        val onYouTube = youtube.playlists()
        val pairs = store.pairs()
        fun lost(ids: Collection<String>, known: (PlaylistPair) -> String?) = ids.isEmpty() && pairs.any { !it.ended && known(it) != null }
        val ownSpotify = onSpotify.items.filter { it.canChange(userId) }.associate { it.id to it.name }
        val ownYouTube = onYouTube.items.associate { it.id to it.name }
        fun inDoubt(counted: Boolean, names: Map<String, String>) = !counted || names.values.any { it.isBlank() }
        val lists = Lists(
            ownSpotify,
            ownYouTube,
            onSpotify.items.filter { it.ownerId == userId }.mapTo(HashSet()) { it.id },
            setOfNotNull(Side.Spotify.takeIf { inDoubt(onSpotify.counted, ownSpotify) }, Side.YouTube.takeIf { inDoubt(onYouTube.counted, ownYouTube) }),
        )
        if (!onSpotify.complete || !onYouTube.complete) return listOf(ListReport(ALL, untouched = Untouched.PartialListing))
        if (lost(onSpotify.items.map { it.id }) { it.spotifyId } || lost(lists.youtube.keys) { it.youtubeId }) {
            return listOf(ListReport(ALL, untouched = Untouched.SuspiciouslyEmpty))
        }
        val chosen = (pairs + newPairs(pairs, lists, choice)).filter { !it.ended && it.isChosen(choice, lists) }
        return chosen.map { pair ->
            try {
                sync(pair, lists, Ways(carryRemovals, allowed[pair.id], goOn))
            } catch (e: Exception) {
                if (e.stopsRun) throw e
                ListReport(pair.id, untouched = Untouched.Failed)
            }.copy(name = pair.name)
        }
    }

    private fun SpotifyPlaylist.canChange(userId: String) = ownerId == userId || collaborative

    private fun PlaylistPair.isChosen(choice: PlaylistChoice, lists: Lists) = spotifyId in choice.spotifyIds ||
        youtubeId in choice.youtubeIds ||
        (choice.all && (spotifyId == null || spotifyId in lists.ownOnSpotify || spotifyId !in lists.spotify))

    /** Chosen playlists without a twin yet. Two of the same name are taken for twins, when each side has only one. */
    private fun newPairs(pairs: List<PlaylistPair>, lists: Lists, choice: PlaylistChoice): List<PlaylistPair> {
        val freeSpotify = lists.spotify - pairs.mapNotNull { it.spotifyId }.toSet()
        val freeYouTube = lists.youtube - pairs.mapNotNull { it.youtubeId }.toSet()
        val fromSpotify = freeSpotify.named().filterKeys { it in choice.spotifyIds || (choice.all && it in lists.ownOnSpotify) }.map { (id, name) ->
            PlaylistPair(id = id, name = name, spotifyId = id, youtubeId = twin(name, freeSpotify, freeYouTube))
        }
        val taken = fromSpotify.mapNotNull { it.youtubeId }.toSet()
        val fromYouTube = (freeYouTube - taken).named().filterKeys { it in choice.youtubeIds || choice.all }.map { (id, name) ->
            PlaylistPair(id = "youtube-$id", name = name, spotifyId = twin(name, freeYouTube, freeSpotify), youtubeId = id)
        }
        return fromSpotify + fromYouTube
    }

    /** A playlist whose name didn't come can't be paired by it. */
    private fun Map<String, String>.named() = filterValues { it.isNotBlank() }

    private fun twin(name: String, here: Map<String, String>, there: Map<String, String>): String? {
        if (here.values.count { it == name } != 1) return null
        return there.entries.singleOrNull { it.value == name }?.key
    }

    private suspend fun sync(pair: PlaylistPair, lists: Lists, ways: Ways): ListReport {
        val missing = when {
            pair.spotifyId == null -> Side.Spotify
            pair.youtubeId == null -> Side.YouTube
            else -> null
        }
        if (missing == null) return syncExisting(pair, lists, ways)

        val complete = adopt(pair, missing, lists)
        if (complete != null) return syncExisting(complete, lists, ways)
        // It may be the one that couldn't be read.
        if (missing in lists.uncounted) return ListReport(pair.id, untouched = Untouched.PartialListing)
        // An earlier run was stopped while making it. It may exist without being listed yet.
        if (isRecent(pair.madeAtMs)) return ListReport(pair.id, unfinished = true)
        ways.goOn()
        val made = make(pair, missing)
        return syncSongs(made, justMade = missing, ways)
    }

    /** The playlist an interrupted run made, if it is listed by now. */
    private suspend fun adopt(pair: PlaylistPair, missing: Side, lists: Lists): PlaylistPair? {
        if (pair.madeAtMs == 0L) return null
        val taken = store.pairs().mapNotNull { if (missing == Side.Spotify) it.spotifyId else it.youtubeId }.toSet()
        val id = (lists.names(missing) - taken).entries.singleOrNull { it.value == pair.name }?.key ?: return null
        return pair.withId(missing, id).also { save(it) }
    }

    private suspend fun make(pair: PlaylistPair, side: Side): PlaylistPair {
        val started = pair.copy(madeAtMs = time.now())
        save(started)
        return withContext(NonCancellable) { // made and noted in one go, or the next run would make another
            val id = if (side == Side.Spotify) spotify.createPlaylist(pair.name) else youtube.createPlaylist(pair.name)
            started.withId(side, id).also { save(it) }
        }
    }

    private fun PlaylistPair.withId(side: Side, id: String) = if (side == Side.Spotify) copy(spotifyId = id) else copy(youtubeId = id)

    private suspend fun syncExisting(pair: PlaylistPair, lists: Lists, ways: Ways): ListReport {
        val unlisted = pair.spotifyId !in lists.spotify || pair.youtubeId !in lists.youtube
        if (unlisted) {
            if (isRecent(pair.madeAtMs)) return ListReport(pair.id, unfinished = true)
            // Missing from the list and not there when asked for by itself: the user deleted it.
            val deleted = spotify.playlistSongs(pair.spotifyId!!) == null || youtube.playlistSongs(pair.youtubeId!!) == null
            if (deleted) {
                ways.goOn()
                save(pair.copy(ended = true))
                return ListReport(pair.id, untouched = Untouched.DeletedByUser)
            }
            return ListReport(pair.id, untouched = Untouched.PartialListing)
        }
        val named = carryName(pair, lists, ways)
        save(named)
        return syncSongs(named, justMade = null, ways)
    }

    /** The side whose name changed gives the name; Spotify when both did. */
    private suspend fun carryName(pair: PlaylistPair, lists: Lists, ways: Ways): PlaylistPair {
        val onSpotify = lists.spotify.getValue(pair.spotifyId!!)
        val onYouTube = lists.youtube.getValue(pair.youtubeId!!)
        if (onSpotify.isBlank() || onYouTube.isBlank()) return pair // no playlist is without a name, so it just didn't come
        if (onSpotify == onYouTube) return pair.copy(name = onSpotify)
        if (isRecent(pair.renamedAtMs)) return pair // the lists may still show the old name
        val name = if (onSpotify != pair.name) onSpotify else onYouTube
        ways.goOn()
        if (onSpotify == name) youtube.renamePlaylist(pair.youtubeId, name) else spotify.renamePlaylist(pair.spotifyId, name)
        return pair.copy(name = name, renamedAtMs = time.now())
    }

    private suspend fun syncSongs(pair: PlaylistPair, justMade: Side?, ways: Ways) = songs.run(
        PairedPlaylists(pair.id, pair.spotifyId!!, pair.youtubeId!!, justMade, spotify, youtube),
        ways.carryRemovals,
        ways.allowed,
        ways.goOn,
    )

    private suspend fun save(pair: PlaylistPair) {
        val pairs = store.pairs()
        store.save(if (pairs.any { it.id == pair.id }) pairs.map { if (it.id == pair.id) pair else it } else pairs + pair)
    }

    private fun isRecent(atMs: Long) = time.now() - atMs < Known.SETTLING_MS

    companion object {
        /** The [ListReport.list] of a problem that stopped all playlists. */
        const val ALL = "playlists"
    }
}
