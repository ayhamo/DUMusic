/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.fork.HomeOrder
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.simpmusic.server.bridge.PlayerBridge
import com.maxrave.simpmusic.server.http.HttpFailure
import com.maxrave.simpmusic.server.http.ServerEvent
import com.maxrave.simpmusic.server.http.decodeBody
import com.maxrave.simpmusic.server.http.listId
import com.maxrave.simpmusic.server.http.postCommand
import com.maxrave.simpmusic.server.http.respondJson
import com.maxrave.simpmusic.server.route.page.FoundAlbumDto
import com.maxrave.simpmusic.server.route.page.FoundArtistDto
import com.maxrave.simpmusic.server.route.page.FoundDto
import com.maxrave.simpmusic.server.route.page.FoundPlaylistDto
import com.maxrave.simpmusic.server.route.page.FoundSongDto
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.request.receiveText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.serialization.Serializable
import org.simpmusic.fork.ownmusic.OwnItem
import org.simpmusic.fork.ownmusic.OwnLibrary
import org.simpmusic.fork.ownmusic.OwnList
import org.simpmusic.fork.ownmusic.OwnMixes
import org.simpmusic.fork.ownmusic.OwnPlaylists
import org.simpmusic.fork.ownmusic.OwnSources
import org.simpmusic.fork.ownmusic.SourceState
import org.simpmusic.fork.ownmusic.few
import org.simpmusic.fork.ownmusic.lists
import org.simpmusic.fork.ownmusic.kept.KeptList
import org.simpmusic.fork.ownmusic.kept.KeptMusic
import org.simpmusic.fork.ownmusic.ownCoverText
import org.simpmusic.fork.ownmusic.ownQueue
import org.simpmusic.fork.ownmusic.toQueue
import org.simpmusic.fork.ownmusic.toTrack
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SearchHits
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceAlbum
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.spotifyapp.SpotifyOptions

@Serializable
internal data class OwnLibrarySourceDto(
    val id: String,
    val name: String,
    val lists: List<OwnList>,
    val songOrders: List<SongOrder>,
    val albumOrders: List<AlbumOrder>,
    val needsLogin: Boolean,
    val scanning: Boolean,
)

/** [version] is another one when songs may have come or gone, so lists load again. */
@Serializable
internal data class OwnLibrarySourcesDto(val version: Int, val sources: List<OwnLibrarySourceDto>)

@Serializable
internal data class OwnNextDto(val offset: Int, val limit: Int)

@Serializable
internal data class OwnGenreDto(val id: String, val name: String)

/** A part of one list, whose rows are [genres] in the list of those. */
@Serializable
internal data class OwnListDto(val items: List<FoundDto>, val genres: List<OwnGenreDto>, val next: OwnNextDto?)

@Serializable
internal data class OwnPageDto(
    val id: String,
    val kind: ItemKind,
    val title: String,
    val subtitle: String,
    val artwork: String?,
    val songs: List<Track>,
    val albums: List<FoundAlbumDto>,
    val next: OwnNextDto?,
    val editable: Boolean,
    val hasRadio: Boolean,
    /** Whether it can be kept on this device. */
    val canKeep: Boolean,
)

@Serializable
internal data class OwnSongsDto(val songs: List<Track>, val next: OwnNextDto?)

@Serializable
internal data class OwnShelfDto(val source: String, val name: String, val order: AlbumOrder, val albums: List<FoundAlbumDto>)

/** [few] is for a search of everything, the others for one of their kind. */
@Serializable
internal data class OwnHitsDto(val few: List<FoundDto>, val songs: List<FoundDto>, val albums: List<FoundDto>, val artists: List<FoundDto>)

/** Of Home: a source by its id, or one of [HomeOrder]'s two, which have no [name]. */
@Serializable
internal data class HomePartDto(val id: String, val name: String?, val shown: Boolean)

@Serializable
internal data class HomeOrderDto(val order: List<String>)

@Serializable
internal data class PlayOwnDto(val tracks: List<Track>, val index: Int, val name: String, val from: String?)

@Serializable
internal data class PlayOwnPageDto(val id: String, val shuffled: Boolean)

@Serializable
internal data class OwnIdDto(val id: String)

@Serializable
internal data class OwnRadioDto(val started: Boolean)

/** [seen] are the songs the app has shown, which are all there are when it [isWhole]. */
@Serializable
internal data class RemoveOwnDto(val id: String, val seen: List<String>, val isWhole: Boolean, val index: Int)

@Serializable
internal data class ReorderOwnDto(val id: String, val seen: List<String>, val wanted: List<String>)

private fun SourceState.toDto() =
    OwnLibrarySourceDto(
        id = account.id,
        name = account.name,
        lists = source?.lists.orEmpty(),
        songOrders = source?.songOrders.orEmpty(),
        albumOrders = source?.albumOrders.orEmpty(),
        needsLogin = needsLogin,
        scanning = scanning,
    )

private fun Page.toDto() = OwnNextDto(offset, limit)

private fun SourceAlbum.toFound() =
    FoundAlbumDto(key.toString(), name, artists.map { it.name }, year?.toString().orEmpty(), ownCoverText(cover, key))

/** [from] is the source's name, which a station's row has in place of an artist. Null for a genre. */
internal fun OwnItem.toFound(from: String = ""): FoundDto? =
    when (this) {
        is OwnItem.Song -> FoundSongDto(song.toTrack())
        is OwnItem.Station -> FoundSongDto(station.toTrack(from))
        is OwnItem.Album -> album.toFound()
        is OwnItem.Artist -> FoundArtistDto(key.toString(), artist.name, ownCoverText(artist.cover, key))
        is OwnItem.Playlist -> FoundPlaylistDto(key.toString(), playlist.name, "", ownCoverText(playlist.cover, key), radio = false)
        is OwnItem.Genre -> null
    }

internal fun SearchHits.toDto() =
    OwnHitsDto(
        few = few().mapNotNull { it.toFound() },
        songs = songs.map { FoundSongDto(it.toTrack()) },
        albums = albums.map { it.toFound() },
        artists = artists.mapNotNull { OwnItem.Artist(it).toFound() },
    )

private fun sources(own: OwnSources): Flow<OwnLibrarySourcesDto> =
    combine(own.all, own.version) { all, version -> OwnLibrarySourcesDto(version, all.map { it.toDto() }) }.distinctUntilChanged()

internal fun homeParts(saved: String?, sources: Map<String, String>, spotify: Boolean): List<HomePartDto> =
    HomeOrder.of(saved, sources.keys.toList()).map { HomePartDto(it, sources[it], shown = it != HomeOrder.SPOTIFY || spotify) }

private fun homeParts(own: OwnSources, dataStore: DataStoreManager, spotify: SpotifyOptions): Flow<List<HomePartDto>> =
    combine(dataStore.getString(HomeOrder.PREF), own.all, spotify.mixes) { saved, all, mixes ->
        homeParts(saved, all.associate { it.account.id to it.account.name }, mixes)
    }.distinctUntilChanged()

/** "own-songs" is for what doesn't care how a scan is going. */
internal fun ownLibraryEvents(own: OwnSources, dataStore: DataStoreManager, spotify: SpotifyOptions): Flow<ServerEvent> =
    flow {
        // Before anything asks, so that reading the accounts isn't news to a page that waited for it.
        own.start()
        emitAll(
            merge(
                sources(own).drop(1).tells("own-library"),
                own.version.drop(1).tells("own-songs"),
                homeParts(own, dataStore, spotify).drop(1).tells("home-order"),
            ),
        )
    }

private fun String.toKey(): SourceKey = SourceKey.parse(this) ?: throw HttpFailure(HttpStatusCode.BadRequest, "Not a key of the user's own music")

private fun ApplicationCall.number(value: String?): Int =
    value?.toIntOrNull() ?: throw HttpFailure(HttpStatusCode.BadRequest, "A list is read in parts")

/** What a source has to say goes to the app as it is. */
private suspend fun <T> asked(work: suspend () -> T): T =
    try {
        work()
    } catch (error: SourceException) {
        throw HttpFailure(HttpStatusCode.BadGateway, error.message.orEmpty())
    }

internal fun Route.ownLibraryRoutes(
    own: OwnSources,
    library: OwnLibrary,
    mixes: OwnMixes,
    playlists: OwnPlaylists,
    kept: KeptMusic,
    dataStore: DataStoreManager,
    spotify: SpotifyOptions,
    bridge: PlayerBridge,
) {
    get("/fork/own-library/sources") {
        own.start()
        call.respondJson(sources(own).first())
    }
    get("/fork/own-library/list") {
        val query = call.request.queryParameters
        val state = own.all.value.find { it.account.id == query["source"] }
        val source = state?.source ?: throw HttpFailure(HttpStatusCode.NotFound, "This source was removed, or needs you to sign in again")
        val list = OwnList.entries.find { it.name == query["list"] } ?: throw HttpFailure(HttpStatusCode.BadRequest, "No such list")
        val page = Page(call.number(query["offset"]), call.number(query["limit"]))
        val found =
            asked {
                library.list(
                    source,
                    list,
                    SongOrder.entries.find { it.name == query["songOrder"] },
                    AlbumOrder.entries.find { it.name == query["albumOrder"] },
                    page,
                )
            }
        val genres = found.items.filterIsInstance<OwnItem.Genre>().map { OwnGenreDto(it.key.toString(), it.genre.name) }
        call.respondJson(OwnListDto(found.items.mapNotNull { it.toFound(state.account.name) }, genres, found.next?.toDto()))
    }
    get("/fork/own-library/page") {
        val key = call.listId().toKey()
        val page = asked { library.page(key) }
        call.respondJson(
            OwnPageDto(
                id = key.toString(),
                kind = key.kind,
                title = page.title,
                subtitle = page.subtitle,
                artwork = page.cover?.let { ownCoverText(it, key) },
                songs = page.songs.map { it.toTrack() },
                albums = page.albums.map { it.toFound() },
                next = page.next?.toDto(),
                editable = page.editable,
                // For an album or a list its songs are what one wants to hear; its radio is one of their menus away.
                hasRadio = key.kind == ItemKind.Artist && mixes.canStart(key),
                canKeep = (key.kind == ItemKind.Album || key.kind == ItemKind.Playlist) && own.canKeep(key),
            ),
        )
    }
    postCommand("/fork/own-library/keep") { body ->
        val page = asked { library.page(body.decodeBody<OwnIdDto>().id.toKey()) }
        kept.keep(KeptList(page.key, page.title, page.subtitle, page.cover, page.songs))
    }
    get("/fork/own-library/more") {
        val query = call.request.queryParameters
        val key = call.listId().toKey()
        val page = Page(call.number(query["offset"]), call.number(query["limit"]))
        val more = asked { library.songs(key, page) }
        call.respondJson(OwnSongsDto(more.items.map { it.toTrack() }, more.next?.toDto()))
    }
    get("/fork/own-library/songs") {
        val key = call.listId().toKey()
        call.respondJson(OwnSongsDto(asked { playlists.songs(key) }.map { it.toTrack() }, null))
    }
    get("/fork/own-library/shelves") {
        own.start()
        val shelves = library.shelves(own.all.value.mapNotNull { it.source })
        call.respondJson(shelves.map { OwnShelfDto(it.albums.first().key.source, it.source, it.order, it.albums.map { album -> album.toFound() }) })
    }
    get("/fork/own-library/search") {
        own.start()
        val text = call.request.queryParameters["q"].orEmpty().trim()
        val sources = own.all.value.mapNotNull { it.source }
        val hits = if (text.isEmpty() || sources.isEmpty()) SearchHits() else library.search(sources, text)
        call.respondJson(hits.toDto())
    }
    get("/fork/own-library/home-order") {
        own.start()
        call.respondJson(homeParts(own, dataStore, spotify).first())
    }
    postCommand("/fork/own-library/home-order") { body ->
        val now = homeParts(own, dataStore, spotify).first().map { it.id }
        val wanted = body.decodeBody<HomeOrderDto>().order.filter(now::contains)
        dataStore.putString(HomeOrder.PREF, HomeOrder.text(HomeOrder.with(now, wanted)))
    }
    postCommand("/fork/own-library/play") { body ->
        val (tracks, index, name, from) = body.decodeBody<PlayOwnDto>()
        bridge.play(ownQueue(tracks, index, name, from?.toKey()) ?: throw HttpFailure(HttpStatusCode.BadRequest, "Track index is out of range"))
    }
    postCommand("/fork/own-library/play-page") { body ->
        val (id, shuffled) = body.decodeBody<PlayOwnPageDto>()
        val key = id.toKey()
        val (page, songs) = asked { library.page(key).let { it to library.everySong(it) } }
        val tracks = songs.map { it.toTrack() }
        ownQueue(if (shuffled) tracks.shuffled() else tracks, 0, page.title, key.takeUnless { shuffled })?.let(bridge::play)
    }
    post("/fork/own-library/radio") {
        val key = call.receiveText().decodeBody<OwnIdDto>().id.toKey()
        val queue = asked { mixes.start(key)?.toQueue(library.page(key).title) }
        queue?.let(bridge::play)
        call.respondJson(OwnRadioDto(started = queue != null))
    }
    postCommand("/fork/own-library/remove") { body ->
        val (id, seen, isWhole, index) = body.decodeBody<RemoveOwnDto>()
        asked { playlists.remove(id.toKey(), seen.map { it.toKey() }, isWhole, index) }
    }
    postCommand("/fork/own-library/reorder") { body ->
        val (id, seen, wanted) = body.decodeBody<ReorderOwnDto>()
        asked { playlists.reorder(id.toKey(), seen.map { it.toKey() }, wanted.map { it.toKey() }) }
    }
    postCommand("/fork/own-library/delete") { body ->
        asked { playlists.delete(body.decodeBody<OwnIdDto>().id.toKey()) }
        own.listsChanged()
    }
}
