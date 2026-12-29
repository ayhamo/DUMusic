/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.match

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.simpmusic.fork.spotify.DAY_MS
import org.simpmusic.fork.spotify.Time
import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.model.YouTubeSong

/** Finds Spotify songs on YouTube Music and remembers what it found. Playlists, sync and history share it. */
class SongMatcher(
    private val store: MatchStore,
    private val youtube: YouTubeSearch,
    private val time: Time = Time(),
) {
    private val editing = Mutex()

    /** Notes [songs] for looking up. What Spotify now says about length and ISRC is added to songs already known. */
    suspend fun remember(songs: Collection<SpotifySong>) = rememberAll(
        songs.filter { it.artists.isNotEmpty() && it.title.isNotBlank() }.map {
            SongMatch(SongKey.of(it), it.title, it.artists, it.album, it.durationMs, isrc = it.isrc, explicit = it.explicit)
        },
    )

    internal suspend fun rememberAll(songs: List<SongMatch>) = editing.withLock {
        val fresh = songs.distinctBy { it.key }
        val found = get(fresh.map { it.key })
        val known = found.filterValues { it.keyToday() == it.key }
        // Keys said less in an earlier version, so a song can sit where another belongs: it moves to its own key. What was found or chosen for a song then goes on under its key of today.
        val shorter = get(fresh.filter { it.key !in known }.map { SongKey.withoutNotes(it.key) })
        val changed = fresh.mapNotNull { song ->
            val saved = known[song.key]
            val old = saved ?: shorter[SongKey.withoutNotes(song.key)]?.takeIf { it.keyToday() == song.key }?.copy(key = song.key)
                ?: return@mapNotNull song
            old.withDetailsOf(song).takeIf { it != saved }
        }
        val freshKeys = fresh.mapTo(HashSet()) { it.key }
        val strays = (found - known.keys).values.map { it.copy(key = it.keyToday()) }.filter { it.key !in freshKeys }
        val home = get(strays.map { it.key }).keys
        val all = changed + strays.filter { it.key !in home }
        if (all.isNotEmpty()) store.put(all)
    }

    private fun SongMatch.withDetailsOf(song: SongMatch): SongMatch {
        val learnedMore = (isrc == null && song.isrc != null) || (durationMs == 0L && song.durationMs > 0)
        val lookAgain = learnedMore && !chosenByUser && certainty != Certainty.Sure
        return copy(
            isrc = isrc ?: song.isrc,
            durationMs = if (durationMs > 0) durationMs else song.durationMs,
            atLeastMs = maxOf(atLeastMs, song.atLeastMs),
            certainty = if (lookAgain) Certainty.Pending else certainty,
        )
    }

    suspend fun get(keys: Collection<String>): Map<String, SongMatch> = 
        keys.distinct().chunked(MOST_KEYS).flatMap { store.get(it) }.associateBy { it.key }

    /** Songs the user may want to check: only a guess was found. */
    suspend fun unsure(): List<SongMatch> = store.withCertainty(Certainty.Unsure)

    suspend fun notFound(): List<SongMatch> = store.withCertainty(Certainty.None)

    /** Whether [match] is due a search: never looked up, or not found a week ago. */
    fun isDue(match: SongMatch): Boolean = when (match.certainty) {
        Certainty.Pending -> true
        Certainty.None -> !match.chosenByUser && time.now() - match.lookedUpAtMs >= RETRY_AFTER_MS
        else -> false
    }

    /**
     * Looks up to [limit] of the songs in [keys] that are due, telling [onFound] after each. Stops with the search's
     * exception when YouTube Music can't be asked; what was found until then is kept. A song that another lookup found
     * meanwhile isn't searched again, but counts and is told like the others.
     */
    suspend fun findDue(keys: Collection<String>, limit: Int, onFound: suspend (SongMatch) -> Unit = {}): Int {
        val known = get(keys)
        val due = keys.distinct().mapNotNull { known[it] }.filter(::isDue).take(limit)
        var searched = false
        for (match in due) {
            val now = store.get(listOf(match.key)).firstOrNull() ?: match
            if (!isDue(now)) {
                onFound(now)
                continue
            }
            if (searched) time.pause(GAP_MS)
            searched = true
            onFound(find(now))
        }
        return due.size
    }

    private suspend fun find(match: SongMatch): SongMatch {
        val (verdict, songs) = search(match)
        fun Recording.song() = songs.first { it.videoId == id }
        return editing.withLock {
            val now = store.get(listOf(match.key)).firstOrNull() ?: match
            if (now.chosenByUser) return@withLock now // chosen while the search ran
            now.copy(
                certainty = verdict.certainty,
                song = verdict.best?.song(),
                candidates = verdict.candidates.map { it.song() },
                lookedUpAtMs = time.now(),
            ).also { store.put(listOf(it)) }
        }
    }

    /** By ISRC, which names the recording; then by title and artist; then by the title without its brackets. */
    private suspend fun search(match: SongMatch): Pair<Verdict, List<YouTubeSong>> {
        val wanted = Recording(match.key, match.title, match.artists, match.durationMs, match.atLeastMs, match.explicit)
        val artist = ArtistNames.main(match.artists.first())
        suspend fun ask(query: String) = youtube.songs(query).let { MatchJudge.judge(wanted, it.map(YouTubeSong::recording)) to it }

        if (match.isrc != null) {
            val byIsrc = try {
                ask(match.isrc)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null // the search by name decides whether YouTube Music can be asked at all
            }
            if (byIsrc?.first?.certainty == Certainty.Sure) return byIsrc
        }
        val byTitle = ask("${match.title} $artist")
        val name = SongKey.name(match.title)
        if (byTitle.first.certainty != Certainty.None || name == plainText(match.title)) return byTitle
        return ask("$name $artist")
    }

    /**
     * The user's correction: [song] is the right one, or null for "not on YouTube Music". It holds until changed again.
     * Plays already in the statistics are moved by `HistoryPlacer.moveTo`.
     */
    suspend fun choose(key: String, song: YouTubeSong?) = editing.withLock {
        val match = store.get(listOf(key)).firstOrNull() ?: return@withLock
        store.put(
            listOf(match.copy(certainty = if (song == null) Certainty.None else Certainty.Sure, song = song, chosenByUser = true)),
        )
    }

    companion object {
        const val GAP_MS = 400L

        /** What a database takes in one question. */
        private const val MOST_KEYS = 500
        const val RETRY_AFTER_MS = 7 * DAY_MS
    }
}
