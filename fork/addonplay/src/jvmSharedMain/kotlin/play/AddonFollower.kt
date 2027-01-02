/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay.play

import com.maxrave.domain.fork.addons.ComingCopy
import com.maxrave.domain.fork.addons.ComingCopy.Step
import com.maxrave.domain.fork.addons.PlayingQuality
import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.simpmusic.fork.addonplay.store.AddonBook
import org.simpmusic.fork.addons.Addon
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.AddonResolver
import org.simpmusic.fork.addons.Song
import org.simpmusic.fork.addons.Tier
import org.simpmusic.fork.addons.check.Refusal
import org.simpmusic.fork.addons.pick.Quality
import org.simpmusic.fork.addons.resolve.AddonOptions

/**
 * Watches what plays and brings the addons' copies in. The playing song always starts at once, from whatever is
 * there; its copy takes over when it is ready. The next song is only searched for, and its copy opened shortly
 * before it is needed, because every opened copy counts against the user's limits.
 *
 * It stands still while the user has no addon that is on.
 */
internal class AddonFollower(
    private val book: AddonBook,
    private val resolver: AddonResolver,
    private val finder: CopyFinder,
    private val player: AddonPlayer,
    private val scope: CoroutineScope,
    private val now: () -> Long,
) {
    /** What is known of one song. */
    private class Work(
        /** The user asked for it, so it is looked for even while a copy plays. */
        @Volatile var wanted: Boolean = false,
    ) {
        @Volatile var ready: ReadyCopy? = null

        @Volatile var job: Job? = null

        /** What the running search does. */
        @Volatile var coming: ComingCopy? = null

        @Volatile var tryAt = 0L

        @Volatile var searched = false

        /** The one look for something better than a lossy copy was taken. */
        @Volatile var lookedHigher = false

        @Volatile var failures = 0

        /** Nothing was found, and the song's ISRC wasn't known then. */
        @Volatile var missedWithoutIsrc = false

        /** For how many ticks the copy has been waiting for data. */
        var stalledTicks = 0

        val busy get() = job?.isActive == true
    }

    private val works = object : LinkedHashMap<String, Work>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Work>) = size > SONGS_KEPT
    }
    /** The song [quality] speaks of. It stays while the player is paused, when it may not say what it holds. */
    @Volatile var shownTrack: Track? = null
        private set
    private val _quality = MutableStateFlow<PlayingQuality?>(null)

    /** How much of [shownTrack] was left when the player last spoke of it. */
    private var leftSec = 0.0

    /** Null while no addon is on. */
    val quality: StateFlow<PlayingQuality?> = _quality.asStateFlow()

    fun start() = scope.launch {
        book.active.collectLatest { active ->
            _quality.value = null
            if (active.isEmpty()) return@collectLatest
            val addons = active.map { it.addon }
            while (true) {
                guarded("one look at the player") { tick(addons) }
                delay(TICK_MS)
            }
        }
    }

    /** What goes wrong in [work], such as a full disk, ends it alone and not the app. */
    private suspend fun guarded(name: String, work: suspend () -> Unit) {
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Its message could hold an address.
            Logger.w("Addons", "$name failed: ${e.javaClass.simpleName}")
        }
    }

    /** The copy a player may start [videoId] with right now. */
    fun readyFor(videoId: String): ReadyCopy? = known(videoId)?.ready?.takeIf { it.fresh(now()) && isAllowed(it) }

    /** A copy stopped working while it played. The player goes on with YouTube by itself. */
    fun failed(ready: ReadyCopy, notDecoded: Boolean) {
        val work = work(ready.song.id)
        if (work.ready === ready) work.ready = null
        work.failures++
        work.tryAt = now() + if (work.failures > 1) MISS_MS else RETRY_MS
        if (notDecoded) resolver.refuse(ready.song, ready.copy, Refusal("couldn't be decoded"))
    }

    /** A newer link to the very same file, or null. */
    suspend fun renew(ready: ReadyCopy): Boolean {
        val addon = book.active.value.find { it.addon.id == ready.copy.addonId }?.addon ?: return false
        resolver.forgetLinks(ready.song)
        val atmos = ready.format.atmos
        val options = options(atmos || book.atmos.value, null).copy(atmosWaits = !atmos)
        val copy = resolver.open(listOf(addon), ready.song, options).copy ?: return false
        if (copy.rowId != ready.copy.rowId || copy.transport != ready.copy.transport) return false
        ready.copy = copy
        return true
    }

    /** "Upgrade quality", or another source chosen: everything known of the song is dropped and it is looked for now. */
    fun again(song: Song) {
        val work = work(song.id)
        work.job?.cancel()
        resolver.forget(song)
        synchronized(works) { works[song.id] = Work(wanted = true) }
    }

    /** YouTube was chosen for [videoId]: nothing found for it is used any more. */
    fun leave(videoId: String) {
        val work = work(videoId)
        work.job?.cancel()
        synchronized(works) { works[videoId] = Work() }
    }

    internal suspend fun tick(addons: List<Addon>) {
        val now = player.now()
        if (now != null && now.playing) {
            playing(now, addons)
            coming(now, addons)
        }
        // Nothing to say while songs change over; what was said names its song.
        if (now != null) {
            shownTrack = now.track
            leftSec = now.leftSec
            _quality.value = shown(now)
        } else {
            // The PC's player says nothing of a song that is paused; its copy may be ready meanwhile.
            _quality.value?.let { said -> _quality.value = said.copy(coming = coming(said.videoId, said.addonId != null, playing = false, leftSec)) }
        }
    }

    private suspend fun playing(now: Now, addons: List<Addon>) {
        val song = now.track.song
        if (isStuck(now)) {
            failed(now.source!!, notDecoded = false)
            player.reload()
            return
        }
        if (now.stalled) return
        if (!now.track.usable || now.positionSec < SETTLE_SEC || now.leftSec < WORTH_SEC) return
        val choice = book.choice(song.id)
        if (choice == AddonBook.YOUTUBE) {
            if (now.source != null && player.swap(song.id, null) == Swap.FAILED) player.reload()
            return
        }
        val source = now.source
        if (source != null && !isWanted(source)) {
            // Atmos was switched off: YouTube at once, and the song is asked for again in stereo.
            again(song)
            if (player.swap(song.id, null) == Swap.FAILED) player.reload()
            return
        }
        val work = work(song.id)
        // Read before the copy: a search that ends in between has left one, and must not begin again.
        val busy = work.busy
        val ready = work.ready?.takeIf(::isAllowed)
        val asked = asked(addons, choice)
        // The lyrics came after the search and told the ISRC: the kept answers are matched once more.
        if (work.missedWithoutIsrc && !work.busy && song.withIsrc().isrc != null) {
            work.missedWithoutIsrc = false
            work.tryAt = 0
        }
        when {
            // The very file that plays was found again.
            ready != null && source != null && ready !== source && ready.copy.isSameFile(source.copy) -> work.ready = source
            ready != null && ready !== source -> {
                shownTrack = now.track
                _quality.value = shown(now) // taking over takes a while
                take(work, ready)
            }
            busy || now() < work.tryAt -> Unit
            work.wanted -> {
                work.wanted = false
                look(work, now.track, asked, Quality.LOSSY)
            }
            source == null || asked.none { it.id == source.copy.addonId } && choice != null -> look(work, now.track, asked, Quality.LOSSY)
            !work.lookedHigher -> {
                work.lookedHigher = true
                Quality.upgradeWanted(source.format, Tier.LOSSLESS, fromCache = false)?.let { look(work, now.track, asked, it.minRank) }
            }
        }
    }

    private fun AddonCopy.isSameFile(other: AddonCopy) = addonId == other.addonId && rowId == other.rowId && format.atmos == other.format.atmos

    private fun isWanted(copy: ReadyCopy) = !copy.format.atmos || book.atmos.value

    /** Nothing new begins from an addon that was removed or switched off; what plays may play on. */
    private fun isAllowed(copy: ReadyCopy) = isWanted(copy) && book.active.value.any { it.addon.id == copy.copy.addonId }

    /** A copy that waits this long for data gives way to YouTube. */
    private fun isStuck(now: Now): Boolean {
        val work = known(now.track.song.id) ?: return false
        work.stalledTicks = if (now.stalled && now.source != null) work.stalledTicks + 1 else 0
        return work.stalledTicks >= STUCK_TICKS
    }

    private suspend fun take(work: Work, ready: ReadyCopy) {
        if (player.swap(ready.song.id, ready) != Swap.FAILED) return
        work.ready = null
        work.tryAt = now() + MISS_MS
    }

    private suspend fun coming(now: Now, addons: List<Addon>) {
        val track = player.next() ?: return
        val id = track.song.id
        if (!track.usable || id == now.track.song.id) return
        val choice = book.choice(id)
        if (choice == AddonBook.YOUTUBE) return
        val work = work(id)
        val asked = asked(addons, choice)
        // Its length arrives with its first bytes, and tells the right row from a remix.
        if (!work.searched && (track.song.durationSec != null || now.positionSec > LENGTH_WAIT_SEC)) {
            work.searched = true
            scope.launch { guarded("a search") { resolver.find(asked, track.song.withIsrc(), options(book.atmos.value, track.youtubeKbps())) } }
        }
        if (now.nextInSec > OPEN_AHEAD_SEC || work.busy || now() < work.tryAt || readyFor(id) != null) return
        look(work, track, asked, Quality.LOSSY) { player.reloadNext(id) }
    }

    private fun look(work: Work, track: Track, asked: List<Addon>, minRank: Int, then: suspend () -> Unit = {}) {
        work.job = scope.launch {
            guarded("a search") {
                // Also for a search that fails: it may have cost one of the addon's requests.
                work.tryAt = now() + MISS_MS
                val options = options(book.atmos.value, track.youtubeKbps()).copy(minRank = minRank)
                val song = track.song.withIsrc()
                val found = finder.find(asked, song, options) { work.coming = it }
                val passing = found.limited || found.down
                work.tryAt = when {
                    found.ready != null -> 0 // the look for something better may follow at once
                    passing -> now() + PASSING_MS
                    else -> now() + MISS_MS
                }
                // Only for now something was in its way, so that look is still to come.
                if (passing && minRank > Quality.LOSSY) work.lookedHigher = false
                work.missedWithoutIsrc = found.ready == null && !passing && song.isrc == null
                if (found.ready != null) {
                    work.ready = found.ready
                    then()
                }
            }
        }
    }

    /** A chosen addon alone; if it has been removed or switched off, all of them. */
    private fun asked(addons: List<Addon>, choice: String?) = addons.filter { it.id == choice }.ifEmpty { addons }

    private fun options(atmos: Boolean, youtubeKbps: Int?) = AddonOptions(atmos = atmos, youtubeKbps = youtubeKbps)

    private fun shown(now: Now): PlayingQuality {
        val source = now.source
        return PlayingQuality(
            videoId = now.track.song.id,
            badge = source?.let { badgeOf(it.format) },
            looking = source == null && now.track.usable && known(now.track.song.id)?.busy == true,
            addonId = source?.copy?.addonId,
            addonName = source?.copy?.addonName,
            details = source?.format?.summary,
            changeable = now.track.usable,
            coming = if (now.track.usable) coming(now.track.song.id, source != null, now.playing, now.leftSec) else null,
        )
    }

    private fun coming(videoId: String, isHeard: Boolean, playing: Boolean, leftSec: Double): ComingCopy? {
        if (leftSec < WORTH_SEC) return null // it won't take over any more
        val work = known(videoId)?.takeUnless { isHeard } ?: return null
        val ready = work.ready?.takeIf(::isAllowed)
        return if (ready != null) ComingCopy(if (playing) Step.SWITCHING else Step.READY, ready.format.isLossless()) else work.coming?.takeIf { work.busy }
    }

    private val Now.leftSec get() = durationSec - positionSec

    private fun known(videoId: String): Work? = synchronized(works) { works[videoId] }

    private fun work(videoId: String): Work = synchronized(works) { works.getOrPut(videoId) { Work() } }

    private companion object {
        const val TICK_MS = 1000L
        const val STUCK_TICKS = 6
        const val SONGS_KEPT = 200

        const val LENGTH_WAIT_SEC = 15.0

        /** Songs skipped through quickly aren't looked for. */
        const val SETTLE_SEC = 2.0

        /** With less left than this a copy would hardly be heard. */
        const val WORTH_SEC = 25.0
        const val OPEN_AHEAD_SEC = 25.0

        /** A request limit or a lost connection. */
        const val PASSING_MS = 60_000L
        const val RETRY_MS = 30_000L
        const val MISS_MS = 10 * 60_000L
    }
}
