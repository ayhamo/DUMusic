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
package org.simpmusic.fork.sources

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.AlbumPage
import org.simpmusic.fork.sources.model.ArtistPage
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Listing
import org.simpmusic.fork.sources.model.Lyrics
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SavedPlace
import org.simpmusic.fork.sources.model.SearchHits
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceAlbum
import org.simpmusic.fork.sources.model.SourceArtist
import org.simpmusic.fork.sources.model.SourceGenre
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourcePlaylist
import org.simpmusic.fork.sources.model.SourceSong
import org.simpmusic.fork.sources.model.SourceStation
import java.io.Closeable

/**
 * One place the user's own music lives: a server account, a network folder or the device itself.
 *
 * Every source can do what the functions here say. What only some can do is a part of its own that is
 * null when this one can't ([genres], [playlists], [favourites], [ratings], [plays], [lyrics], [mixes], [scan], [radio], [queue]) or a set
 * of what it knows ([songOrders], [albumOrders]), so a screen can leave it out instead of failing.
 *
 * Every call suspends, can be made from any thread, and reports what went wrong as a [SourceException].
 */
interface MusicSource : Closeable {
    val info: SourceInfo

    /** Tries it out: is it there, and does the login work. */
    suspend fun check()

    /** What [songs] can sort by; the first is the usual one. */
    val songOrders: List<SongOrder>

    suspend fun songs(order: SongOrder = songOrders.first(), page: Page = Page()): Listing<SourceSong>

    val albumOrders: List<AlbumOrder>

    suspend fun albums(order: AlbumOrder = albumOrders.first(), page: Page = Page()): Listing<SourceAlbum>

    suspend fun artists(page: Page = Page()): Listing<SourceArtist>

    suspend fun song(key: SourceKey): SourceSong

    suspend fun album(key: SourceKey): AlbumPage

    suspend fun artist(key: SourceKey): ArtistPage

    /** [page] counts for songs, albums and artists each. */
    suspend fun search(query: String, page: Page = Page(limit = 20)): SearchHits

    /** Whether [stream] can give anything but the original file. */
    val convertsStreams: Boolean get() = false

    /** Where to play [song] from. Ask again for every play: the login in it may change. */
    suspend fun stream(song: SourceKey, quality: StreamQuality = StreamQuality.Original): MediaLocation

    /** Where [cover], from an item's `cover`, can be loaded. [sizePx] is a wish; null for the original. */
    suspend fun cover(cover: SourceKey, sizePx: Int? = null): MediaLocation

    val genres: Genres? get() = null
    val playlists: Playlists? get() = null
    val favourites: Favourites? get() = null
    val ratings: Ratings? get() = null
    val plays: PlayReports? get() = null
    val lyrics: LyricsReader? get() = null
    val mixes: Mixes? get() = null
    val scan: Scan? get() = null
    val radio: Radio? get() = null
    val queue: ServerQueue? get() = null

    override fun close() {}
}

/** [id] is the source part of every [SourceKey] it gives out. */
data class SourceInfo(val id: String, val kind: SourceKind, val name: String)

enum class SourceKind { Device, WebDav, Smb, Navidrome, Jellyfin, Emby, Plex }

interface Genres {
    suspend fun all(): List<SourceGenre>

    suspend fun songs(genre: SourceKey, page: Page = Page()): Listing<SourceSong>
}

interface Playlists {
    suspend fun all(): List<SourcePlaylist>

    suspend fun songs(playlist: SourceKey, page: Page = Page()): Listing<SourceSong>

    /** Null when playlists can only be read. */
    val editor: PlaylistEditor? get() = null
}

/**
 * Changes playlists of [SourcePlaylist.editable]. Positions and songs are those of the whole list: who
 * has seen only a part of it reads the rest first.
 */
interface PlaylistEditor {
    /** Some servers don't keep a playlist without songs. */
    suspend fun create(name: String, songs: List<SourceKey> = emptyList()): SourceKey

    suspend fun rename(playlist: SourceKey, name: String)

    suspend fun delete(playlist: SourceKey)

    /** At the end. */
    suspend fun add(playlist: SourceKey, songs: List<SourceKey>)

    /** The songs at [positions], counted from 0. */
    suspend fun remove(playlist: SourceKey, positions: Set<Int>)

    /** The same songs in a new order. Refuses when they aren't the same, because someone else changed the list. */
    suspend fun reorder(playlist: SourceKey, songs: List<SourceKey>)
}

interface Favourites {
    /** What can be a favourite here: songs, and maybe albums and artists. */
    val kinds: Set<ItemKind>

    /** Every favourite there is. */
    suspend fun all(): SearchHits

    suspend fun set(item: SourceKey, favourite: Boolean)
}

/** Stars for songs. A song's own are in [SourceSong.rating]. */
interface Ratings {
    /** [stars] from 1 to 5; 0 takes the rating away. */
    suspend fun set(song: SourceKey, stars: Int)
}

/** Songs of this source that go with one of its items. */
interface Mixes {
    /** What it can start from: songs, and maybe artists. */
    val kinds: Set<ItemKind>

    /** The best first. Empty when the source knows none; [to] itself may be among them. */
    suspend fun similar(to: SourceKey, count: Int = 50): List<SourceSong>
}

/** The queue a server keeps for the account, so that another device can go on with it. It has only one. */
interface ServerQueue {
    /** Null when none is saved. */
    suspend fun read(): SavedPlace?

    /** Replaces what was saved. [current] is one of [songs], which are all this source's. */
    suspend fun save(songs: List<SourceKey>, current: SourceKey, positionMs: Long)
}

interface Radio {
    suspend fun stations(): List<SourceStation>
}

/** Tells the source what was played. A finished play is kept until the source has it, also over a restart. */
interface PlayReports {
    /** Whether [playing] does anything. */
    val showsPlaying: Boolean

    /** Shows [song] as playing now. Worth nothing later, so it isn't kept when it fails. */
    suspend fun playing(song: SourceKey)

    /** Counts a play of [song]. Works offline. */
    suspend fun played(song: SourceKey, startedAtMs: Long)

    /** Sends what is waiting: call it when the network comes back and when the app starts. Gives what is still waiting. */
    suspend fun flush(): Int
}

interface LyricsReader {
    /** The song's own lyrics, or null when it has none. */
    suspend fun lyrics(song: SourceKey): Lyrics?
}

/** For sources that have to look through files. Until the first [run] such a source is empty. */
interface Scan {
    val progress: StateFlow<ScanProgress>

    /** Reads what is new or changed since last time. The library fills up while it runs. */
    suspend fun run(): ScanResult

    /** Emits when files changed, so [run] is worth calling. Null when the source can't tell. */
    val changes: Flow<Unit>?
}

/** [total] is 0 while folders are still being listed. */
data class ScanProgress(val running: Boolean = false, val done: Int = 0, val total: Int = 0)

/** [skippedFolders] couldn't be listed this time; their songs stay as they were. */
data class ScanResult(val songs: Int, val filesRead: Int, val skippedFolders: List<String> = emptyList())
