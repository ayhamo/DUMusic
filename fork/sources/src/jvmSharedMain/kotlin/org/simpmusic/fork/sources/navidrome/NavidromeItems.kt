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
package org.simpmusic.fork.sources.navidrome

import org.simpmusic.fork.sources.model.ArtistCredit
import org.simpmusic.fork.sources.model.FileFacts
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Lyrics
import org.simpmusic.fork.sources.model.LyricsLine
import org.simpmusic.fork.sources.model.LyricsWord
import org.simpmusic.fork.sources.model.SourceAlbum
import org.simpmusic.fork.sources.model.SourceArtist
import org.simpmusic.fork.sources.model.SourceGenre
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourcePlaylist
import org.simpmusic.fork.sources.model.SourceSong
import org.simpmusic.fork.subsonic.lyrics.LyricLine
import org.simpmusic.fork.subsonic.lyrics.SongLyrics
import org.simpmusic.fork.subsonic.model.Album
import org.simpmusic.fork.subsonic.model.AlbumWithSongs
import org.simpmusic.fork.subsonic.model.Artist
import org.simpmusic.fork.subsonic.model.ArtistRef
import org.simpmusic.fork.subsonic.model.ArtistWithAlbums
import org.simpmusic.fork.subsonic.model.Genre
import org.simpmusic.fork.subsonic.model.Playlist
import org.simpmusic.fork.subsonic.model.Song
import java.time.DateTimeException
import java.time.OffsetDateTime

/** fork-subsonic's items as this module's. */
internal class NavidromeItems(private val source: String, private val username: String) {
    fun song(song: Song) = SourceSong(
        key = key(ItemKind.Song, song.id),
        title = song.title,
        artists = credits(song.artists, song.artist, song.artistId),
        album = song.album,
        albumKey = song.albumId?.let { key(ItemKind.Album, it) },
        track = song.track.known(),
        disc = song.discNumber.known(),
        year = song.year.known(),
        genres = listOfNotNull(song.genre),
        durationMs = song.duration.known()?.let { it * 1000L },
        cover = cover(song.coverArt),
        file = FileFacts(song.size, song.suffix?.lowercase(), song.bitRate.known(), song.bitDepth.known(), song.samplingRate.known()),
        replayGainDb = song.replayGain?.gain,
        favourite = song.isStarred,
        playCount = song.playCount,
        rating = song.userRating ?: 0,
    )

    fun album(album: Album) = SourceAlbum(
        key = key(ItemKind.Album, album.id),
        name = album.name,
        artists = credits(album.artists, album.artist, album.artistId),
        year = album.year.known(),
        songCount = album.songCount,
        cover = cover(album.coverArt),
        favourite = album.starred != null,
        addedAtMs = album.created?.let(::epochMs),
    )

    fun album(album: AlbumWithSongs) = SourceAlbum(
        key = key(ItemKind.Album, album.id),
        name = album.name,
        artists = credits(album.artists, album.artist, album.artistId),
        year = album.released?.take(4)?.toIntOrNull() ?: album.year.known(),
        songCount = album.songCount ?: album.songs.size,
        cover = cover(album.coverArt),
        favourite = album.starred != null,
    )

    fun artist(artist: Artist) = SourceArtist(
        key(ItemKind.Artist, artist.id), artist.name, artist.albumCount, cover(artist.coverArt), artist.starred != null,
    )

    fun artist(artist: ArtistWithAlbums) = SourceArtist(
        key(ItemKind.Artist, artist.id), artist.name, artist.albums.size, cover(artist.coverArt), artist.starred != null,
    )

    /** An older server doesn't say what is read-only; then only the account's own playlists can be changed. */
    fun playlist(playlist: Playlist) = SourcePlaylist(
        key = key(ItemKind.Playlist, playlist.id),
        name = playlist.name,
        songCount = playlist.songCount,
        cover = cover(playlist.coverArt),
        editable = playlist.readonly?.not() ?: (playlist.owner == null || playlist.owner.equals(username, ignoreCase = true)),
    )

    fun genre(genre: Genre) = SourceGenre(key(ItemKind.Genre, genre.name), genre.name, genre.songCount)

    fun lyrics(lyrics: SongLyrics) = Lyrics(lyrics.lines.map(::line), lyrics.synced, lyrics.language)

    /** The first voice is the one that leads. */
    private fun line(line: LyricLine): LyricsLine {
        val words = line.voices.firstOrNull()?.words.orEmpty()
        return LyricsLine(line.startMs, line.text, line.endMs, words.map { LyricsWord(it.startMs, it.endMs, it.text) })
    }

    fun key(kind: ItemKind, id: String) = SourceKey(source, kind, id)

    private fun cover(id: String?) = id?.let { key(ItemKind.Cover, it) }

    private fun credits(all: List<ArtistRef>, name: String?, id: String?): List<ArtistCredit> =
        all.filter { it.id.isNotEmpty() }.map { ArtistCredit(it.name, key(ItemKind.Artist, it.id)) }
            .ifEmpty { listOfNotNull(name?.let { ArtistCredit(it, id?.let { key(ItemKind.Artist, it) }) }) }

    /** Subsonic servers write 0 for "don't know". */
    private fun Int?.known(): Int? = this?.takeIf { it > 0 }

    private fun epochMs(date: String): Long? = try {
        OffsetDateTime.parse(date).toInstant().toEpochMilli()
    } catch (_: DateTimeException) {
        null
    }
}
