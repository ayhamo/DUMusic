/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.emby

import org.simpmusic.fork.sources.model.ArtistCredit
import org.simpmusic.fork.sources.model.FileFacts
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceAlbum
import org.simpmusic.fork.sources.model.SourceArtist
import org.simpmusic.fork.sources.model.SourceGenre
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourcePlaylist
import org.simpmusic.fork.sources.model.SourceSong
import java.time.DateTimeException
import java.time.OffsetDateTime

/** Emby's items as this module's. */
internal class EmbyItems(private val source: String) {
    fun song(item: EmbyItem): SourceSong {
        val file = item.files.firstOrNull()
        val sound = file?.streams?.firstOrNull { it.type == "Audio" }
        return SourceSong(
            key = key(ItemKind.Song, item.id),
            title = item.name,
            artists = item.artists.map(::credit),
            album = item.album,
            albumKey = item.albumId?.let { key(ItemKind.Album, it) },
            albumArtist = item.albumArtist,
            track = item.track,
            disc = item.disc,
            year = item.year,
            genres = item.genres,
            durationMs = item.ticks?.div(10_000), // 100 nanoseconds each
            cover = cover(item),
            file = FileFacts(file?.size, file?.container?.lowercase(), file?.bitRate?.div(1000), sound?.bitDepth, sound?.sampleRate),
            favourite = item.userData?.favourite,
            playCount = item.userData?.playCount,
            addedAtMs = epochMs(item.created),
        )
    }

    fun album(item: EmbyItem) = SourceAlbum(
        key = key(ItemKind.Album, item.id),
        name = item.name,
        artists = item.albumArtists.map(::credit).ifEmpty { listOfNotNull(item.albumArtist?.let { ArtistCredit(it) }) },
        year = item.year,
        songCount = item.childCount,
        cover = cover(item),
        favourite = item.userData?.favourite,
        addedAtMs = epochMs(item.created),
    )

    fun artist(item: EmbyItem) = SourceArtist(key(ItemKind.Artist, item.id), item.name, null, cover(item), item.userData?.favourite)

    fun playlist(item: EmbyItem) = SourcePlaylist(key(ItemKind.Playlist, item.id), item.name, item.childCount, cover(item), editable = item.canDelete == true)

    fun genre(item: EmbyItem) = SourceGenre(key(ItemKind.Genre, item.id), item.name)

    /** `<item>/<tag>`: the tag changes with the picture. Songs mostly show their album's. */
    private fun cover(item: EmbyItem): SourceKey? {
        val own = item.imageTags["Primary"]?.let { "${item.id}/$it" }
        val picture = own ?: item.albumImageTag?.let { tag -> item.albumId?.let { "$it/$tag" } }
        return picture?.let { key(ItemKind.Cover, it) }
    }

    private fun credit(artist: EmbyArtist) = ArtistCredit(artist.name, artist.id?.ifEmpty { null }?.let { key(ItemKind.Artist, it) })

    private fun key(kind: ItemKind, id: String) = SourceKey(source, kind, id)
}

internal fun epochMs(date: String?): Long? = try {
    date?.let { OffsetDateTime.parse(it).toInstant().toEpochMilli() }?.takeIf { it > 0 }
} catch (_: DateTimeException) {
    null
}
