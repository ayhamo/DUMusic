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
package com.maxrave.media3.fork.own

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.utils.toSongEntity
import com.maxrave.logger.Logger
import com.maxrave.media3.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext
import org.simpmusic.fork.ownmusic.OwnItem
import org.simpmusic.fork.ownmusic.OwnLibrary
import org.simpmusic.fork.ownmusic.OwnList
import org.simpmusic.fork.ownmusic.lists
import org.simpmusic.fork.ownmusic.ownCoverText
import org.simpmusic.fork.ownmusic.resume.ContinueElsewhere
import org.simpmusic.fork.ownmusic.toTrack
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.Sources
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SourceKey

/**
 * "Your music" in Android Auto: the user's sources, their lists, and what is in them. A place in it is
 * `own_music/<source>/<list>/<album, artist, playlist or genre>…`, and a song's id is its place and its key.
 */
internal class OwnMusicInCar(private val context: Context, scope: CoroutineScope) {
    private val sources: Sources by lazy { GlobalContext.get().get() }
    private val library: OwnLibrary by lazy { GlobalContext.get().get() }

    /** What the car shows, so a tapped song plays in the list it was in, also when that list is random. */
    private val shown = object : LinkedHashMap<String, Songs>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Songs>) = size > 8
    }

    private data class Songs(val name: String, val tracks: List<Track>)

    init {
        // Music may be started from the car or a widget without the app ever being on the screen.
        scope.launch { GlobalContext.get().get<ContinueElsewhere>().start() }
    }

    fun has(id: String): Boolean = id == ROOT || id.startsWith("$ROOT/")

    /** The folder, when there is a source for it. */
    suspend fun folder(): List<MediaItem> =
        if (open().isEmpty()) emptyList() else listOf(folder(ROOT, context.getString(R.string.own_music), icon = R.drawable.ic_car_queue_music))

    suspend fun children(place: String): List<MediaItem> =
        try {
            val path = place.split('/')
            when (path.size) {
                1 -> open().let { all -> if (all.size == 1) lists(all.single()) else all.map { folder("$ROOT/${it.info.id}", it.info.name) } }
                2 -> source(path[1])?.let(::lists).orEmpty()
                else -> page(place, path)
            }
        } catch (e: SourceException) {
            Logger.w("OwnMusicInCar", "Can't list this: ${e.problem}")
            emptyList()
        }

    /** The songs of the list that [songId] was tapped in, and that list's name. */
    suspend fun songsAround(songId: String): Pair<String, List<SongEntity>> {
        val place = songId.substringBeforeLast('/')
        val songs = remembered(place) ?: children(place).let { remembered(place) }
        return songs?.name.orEmpty() to songs?.tracks.orEmpty().map { it.toSongEntity() }
    }

    private suspend fun open(): List<MusicSource> = sources.all().mapNotNull { it.source }

    private suspend fun source(id: String) = open().find { it.info.id == id }

    private fun lists(source: MusicSource) =
        source.lists.map { list ->
            val (name, icon) =
                when (list) {
                    OwnList.Songs -> R.string.songs to R.drawable.baseline_album_24
                    OwnList.Albums -> R.string.own_albums to R.drawable.baseline_album_24
                    OwnList.Artists -> R.string.own_artists to R.drawable.baseline_album_24
                    OwnList.Playlists -> R.string.playlists to R.drawable.baseline_playlist_add_24
                    OwnList.Genres -> R.string.own_genres to R.drawable.baseline_album_24
                    OwnList.Radio -> R.string.own_radio to R.drawable.ic_car_queue_music
                }
            folder("$ROOT/${source.info.id}/${list.name}", context.getString(name), icon = icon)
        }

    private suspend fun page(
        place: String,
        path: List<String>,
    ): List<MediaItem> {
        val key = SourceKey.parse(path.last())
        if (key != null) {
            val page = library.page(key)
            if (page.albums.isNotEmpty()) return page.albums.take(MOST).map { item(place, OwnItem.Album(it), "") }
            return songs(place, page.title, page.songs.take(MOST).map { it.toTrack() })
        }
        val source = source(path[1]) ?: return emptyList()
        val list = OwnList.entries.find { it.name == path[2] } ?: return emptyList()
        val items = library.list(source, list, null, null, Page(limit = MOST)).items
        val playable =
            items.mapNotNull {
                when (it) {
                    is OwnItem.Song -> it.song.toTrack()
                    is OwnItem.Station -> it.station.toTrack(source.info.name)
                    else -> null
                }
            }
        return if (playable.isNotEmpty()) songs(place, source.info.name, playable) else items.map { item(place, it, source.info.name) }
    }

    private fun item(
        place: String,
        item: OwnItem,
        by: String,
    ): MediaItem {
        val id = "$place/${item.key}"
        return when (item) {
            is OwnItem.Album -> folder(id, item.album.name, item.album.artists.joinToString(", ") { it.name }, item.album.cover, MediaMetadata.MEDIA_TYPE_ALBUM)
            is OwnItem.Artist -> folder(id, item.artist.name, by, item.artist.cover, MediaMetadata.MEDIA_TYPE_ARTIST)
            is OwnItem.Playlist -> folder(id, item.playlist.name, by, item.playlist.cover, MediaMetadata.MEDIA_TYPE_PLAYLIST)
            is OwnItem.Genre -> folder(id, item.genre.name, by, null, MediaMetadata.MEDIA_TYPE_GENRE)
            is OwnItem.Song, is OwnItem.Station -> error("Not a folder")
        }
    }

    private fun songs(
        place: String,
        name: String,
        tracks: List<Track>,
    ): List<MediaItem> {
        synchronized(shown) { shown[place] = Songs(name, tracks) }
        return tracks.map { track ->
            val artists = track.artists.orEmpty().joinToString(", ") { it.name }
            build("$place/${track.videoId}") {
                setTitle(track.title)
                setSubtitle(artists)
                setArtist(artists)
                setArtworkUri(carArtwork(context, track.thumbnails?.lastOrNull()?.url))
                setIsPlayable(true)
                setIsBrowsable(false)
                setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            }
        }
    }

    private fun remembered(place: String) = synchronized(shown) { shown[place] }

    private fun folder(
        id: String,
        title: String,
        subtitle: String? = null,
        cover: SourceKey? = null,
        type: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        icon: Int? = null,
    ) = build(id) {
        setTitle(title)
        setSubtitle(subtitle)
        setArtist(subtitle)
        setArtworkUri(cover?.let { carArtwork(context, ownCoverText(it, it)) } ?: icon?.let { "android.resource://${context.resources.getResourcePackageName(it)}/drawable/${context.resources.getResourceEntryName(it)}".toUri() })
        setIsPlayable(false)
        setIsBrowsable(true)
        setMediaType(type)
    }

    private fun build(
        id: String,
        describe: MediaMetadata.Builder.() -> Unit,
    ) = MediaItem
        .Builder()
        .setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().apply(describe).build())
        .build()

    private companion object {
        const val ROOT = "own_music"

        /** All rows of a list travel to the car in one message, which may not get larger than 1 MB. */
        const val MOST = 300
    }
}

/** A picture's address as the car can load it: it knows web addresses, but nothing of the user's own sources. */
internal fun carArtwork(
    context: Context,
    address: String?,
): Uri? {
    val cover = address?.substringBefore('?')?.let(SourceKey::parse) ?: return address?.toUri()
    if (cover.kind != ItemKind.Cover) return null
    return Uri.Builder().scheme("content").authority("${context.packageName}.owncover").appendPath(cover.toString()).build()
}
