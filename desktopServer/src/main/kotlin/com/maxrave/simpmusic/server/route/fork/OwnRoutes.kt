/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.simpmusic.server.bridge.fork.Own
import com.maxrave.simpmusic.server.http.HttpFailure
import com.maxrave.simpmusic.server.http.ServerEvent
import com.maxrave.simpmusic.server.http.decodeBody
import com.maxrave.simpmusic.server.http.listId
import com.maxrave.simpmusic.server.http.postCommand
import com.maxrave.simpmusic.server.http.respondJson
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.merge
import kotlinx.serialization.Serializable
import org.simpmusic.fork.ownmusic.SourceForm
import org.simpmusic.fork.ownmusic.SourceState
import org.simpmusic.fork.ownmusic.inWords
import org.simpmusic.fork.ownmusic.info
import org.simpmusic.fork.ownmusic.kept.KeptList
import org.simpmusic.fork.ownmusic.kept.KeptProgress
import org.simpmusic.fork.ownmusic.kept.KeptState
import org.simpmusic.fork.ownmusic.kept.sizeText
import org.simpmusic.fork.ownmusic.ownCoverOf
import org.simpmusic.fork.ownmusic.rate
import org.simpmusic.fork.ownmusic.resume.time
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.device.usualMusicFolders
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey

@Serializable
internal data class OwnSourcesDto(
    val sources: List<OwnSourceDto>,
    /** Where a PC keeps its music, to begin with. */
    val musicFolders: List<String>,
)

/** Never with a password or a token. */
@Serializable
internal data class OwnSourceDto(
    val id: String,
    val kind: SourceKind,
    val name: String,
    val address: String,
    val username: String,
    val folders: List<String>,
    val needsLogin: Boolean,
    /** It looks through files, instead of asking a server that knows its music. */
    val scans: Boolean,
    val scanning: Boolean,
    val scanned: Int,
    val scanTotal: Int,
    val problem: String?,
    val skippedFolders: Int,
    /** Its server keeps a queue for other devices. */
    val hasQueue: Boolean,
)

@Serializable
internal data class OwnSourceIdDto(val id: String)

@Serializable
internal data class OwnCheckDto(val good: Boolean)

/** What the user typed. [replaces] is the source it is a new address or password for. */
@Serializable
internal data class OwnLoginDto(
    val kind: SourceKind,
    val name: String,
    val address: String,
    val username: String,
    val password: String,
    val folders: List<String>,
    val replaces: String?,
)

@Serializable
internal data class OwnPlexDto(
    val name: String,
    val replaces: String?,
)

@Serializable
internal data class OwnPlexServerDto(
    val index: Int,
    val name: String,
)

@Serializable
internal data class OwnAddingDto(
    val busy: Boolean,
    val done: Boolean,
    val problem: String?,
    val plexPage: String?,
    /** The names of the account's servers, once it is signed in. */
    val plexServers: List<String>?,
)

@Serializable
internal data class OwnKeptDto(
    val lists: List<OwnKeptListDto>,
    val have: Int,
    val wanted: Int,
    val size: String,
    val whole: Boolean,
    val working: Boolean,
    /** "Network", "Wifi" or "OfflineMode" while it waits for that. */
    val waiting: String?,
    val problem: String?,
)

@Serializable
internal data class OwnKeptListDto(
    val key: String,
    val title: String,
    val have: Int,
    val wanted: Int,
    val size: String,
    val whole: Boolean,
    /** Its source has it no more. */
    val gone: Boolean,
)

@Serializable
internal data class OwnKeepDto(
    val key: String,
    val title: String,
    val cover: String?,
)

@Serializable
internal data class OwnKeyDto(val key: String)

/** What the menu of a song can offer. */
@Serializable
internal data class OwnSongMenuDto(
    val hasInfo: Boolean,
    val hasRadio: Boolean,
    val canAdd: Boolean,
    val canKeep: Boolean,
    val kept: Boolean,
)

@Serializable
internal data class OwnSongInfoDto(
    val title: String,
    val artists: String,
    val album: String?,
    val year: Int?,
    val genres: String,
    val plays: Long?,
    val file: String,
    val source: String,
    /** Null where songs have no stars. */
    val rating: Int?,
    val canRate: Boolean,
)

@Serializable
internal data class OwnRateDto(
    val id: String,
    val stars: Int,
)

@Serializable
internal data class OwnPlaylistChoiceDto(
    val key: String,
    val name: String,
)

@Serializable
internal data class OwnPlaylistAddDto(
    val id: String,
    val playlist: String,
)

/** False when the playlist had the song already. */
@Serializable
internal data class OwnPlaylistAddedDto(val added: Boolean)

@Serializable
internal data class OwnPlaylistNewDto(
    val id: String,
    val name: String,
)

@Serializable
internal data class OwnContinueDto(val offer: OwnOfferDto?)

@Serializable
internal data class OwnOfferDto(
    val title: String,
    val time: String,
    val songs: Int,
)

internal fun Own.events(): Flow<ServerEvent> =
    merge(
        sources.all.tells("own-sources"),
        adding.form.tells("own-adding"),
        kept.state.tells("own-kept"),
        // What the library's count of downloaded songs is made of. The window reads the library itself at the start.
        merge(kept.all.drop(1), kept.files.drop(1)).tells("own-kept-songs"),
        elsewhere.offer.tells("own-continue"),
    )

internal fun Route.ownRoutes(own: Own) {
    route("/fork/own") {
        // The size wanted is in the address, as the window's artwork.rs writes it.
        get("/cover") {
            val url = call.request.queryParameters["url"]
            val cover = ownCoverOf(url) ?: throw HttpFailure(HttpStatusCode.BadRequest, "A cover of an own song is required")
            val size = url?.substringAfter("?w", "")?.substringBefore('-')?.toIntOrNull()
            call.respondBytes(asked { own.covers.load(own.covers.locate(cover, size)) })
        }
        ownSourceRoutes(own)
        ownKeptRoutes(own)
        ownSongRoutes(own)
        get("/continue") {
            val place = own.elsewhere.offer.value
            call.respondJson(OwnContinueDto(place?.let { OwnOfferDto(it.songs[it.index].title, it.time(), it.songs.size) }))
        }
        postCommand("/continue/look") { own.look() }
        postCommand("/continue/accept") { own.elsewhere.accept() }
        postCommand("/continue/refuse") { own.elsewhere.refuse() }
    }
}

private fun Route.ownSourceRoutes(own: Own) {
    get("/sources") {
        own.sources.start()
        call.respondJson(OwnSourcesDto(own.sources.all.value.map { it.toDto() }, usualMusicFolders()))
    }
    post("/sources/check") {
        val id = call.receiveText().decodeBody<OwnSourceIdDto>().id
        call.respondJson(OwnCheckDto(own.sources.check(id)))
    }
    postCommand("/sources/scan") { own.sources.scan(it.decodeBody<OwnSourceIdDto>().id) }
    postCommand("/sources/remove") { own.sources.remove(it.decodeBody<OwnSourceIdDto>().id) }
    get("/adding") { call.respondJson(own.adding.form.value.toDto()) }
    postCommand("/adding/save") { body ->
        val login = body.decodeBody<OwnLoginDto>()
        own.adding.open(own.account(login.replaces))
        own.adding.edit {
            it.copy(
                kind = login.kind,
                name = login.name,
                address = login.address,
                username = login.username,
                password = login.password,
                folders = login.folders,
            )
        }
        own.adding.save()
    }
    postCommand("/adding/plex") { body ->
        val login = body.decodeBody<OwnPlexDto>()
        own.adding.open(own.account(login.replaces))
        own.adding.edit { it.copy(kind = SourceKind.Plex, name = login.name) }
        own.adding.signInToPlex()
    }
    postCommand("/adding/plex/server") { body ->
        val picked = body.decodeBody<OwnPlexServerDto>()
        val server =
            own.adding.form.value.plexServers
                ?.getOrNull(picked.index) ?: throw HttpFailure(HttpStatusCode.NotFound, "Sign in to Plex again")
        own.adding.edit { it.copy(name = picked.name) }
        own.adding.choosePlexServer(server)
    }
    postCommand("/adding/stop") { own.adding.close() }
}

private fun Route.ownKeptRoutes(own: Own) {
    get("/kept") { call.respondJson(own.kept.state.value.toDto()) }
    postCommand("/kept/keep") { body ->
        val song = body.decodeBody<OwnKeepDto>()
        own.kept.keep(KeptList(song.key.toKey(), song.title, cover = ownCoverOf(song.cover)))
    }
    postCommand("/kept/remove") { own.kept.remove(it.decodeBody<OwnKeyDto>().key.toKey()) }
    postCommand("/kept/remove-all") { own.kept.removeAll() }
    postCommand("/kept/check") { own.kept.sync() }
}

private fun Route.ownSongRoutes(own: Own) {
    get("/song") {
        val song = SourceKey.parse(call.listId())?.takeIf { it.kind == ItemKind.Song }
        if (song == null) return@get call.respondJson(OwnSongMenuDto(hasInfo = false, hasRadio = false, canAdd = false, canKeep = false, kept = false))
        own.sources.start()
        val kept = own.kept.isKept(song)
        call.respondJson(
            OwnSongMenuDto(
                hasInfo = true,
                hasRadio = own.mixes.canStart(song),
                canAdd = own.playlists.canEdit(song),
                canKeep = kept || own.sources.canKeep(song),
                kept = kept,
            ),
        )
    }
    get("/song/info") {
        val info = asked { own.songs.info(call.listId().toKey()) }
        val song = info.song ?: throw HttpFailure(HttpStatusCode.NotFound, "That song isn't there any more")
        call.respondJson(
            OwnSongInfoDto(
                title = song.title,
                artists = song.artists.joinToString(", ") { it.name },
                album = song.album,
                year = song.year,
                genres = song.genres.joinToString(", "),
                plays = song.playCount,
                file = song.file.inWords(),
                source = info.source,
                rating = song.rating,
                canRate = info.canRate,
            ),
        )
    }
    postCommand("/song/rate") { body ->
        val rating = body.decodeBody<OwnRateDto>()
        asked { own.songs.rate(rating.id.toKey(), rating.stars.coerceIn(0, 5)) }
    }
    get("/song/playlists") {
        val found = asked { own.playlists.forSong(call.listId().toKey()) }
        call.respondJson(found.map { OwnPlaylistChoiceDto(it.key.toString(), it.name) })
    }
    post("/song/playlists/add") {
        val request = call.receiveText().decodeBody<OwnPlaylistAddDto>()
        call.respondJson(OwnPlaylistAddedDto(asked { own.playlists.add(request.playlist.toKey(), request.id.toKey()) }))
    }
    postCommand("/song/playlists/create") { body ->
        val request = body.decodeBody<OwnPlaylistNewDto>()
        asked { own.createPlaylist(request.name, request.id.toKey()) }
    }
}

private fun Own.account(id: String?) =
    id?.let { wanted ->
        sources.all.value
            .find { it.account.id == wanted }
            ?.account ?: throw HttpFailure(HttpStatusCode.NotFound, "This source was removed")
    }

internal fun String.toKey(): SourceKey = SourceKey.parse(this) ?: throw HttpFailure(HttpStatusCode.BadRequest, "Not a key of own music")

/** What goes wrong with a source is told in its own words. */
internal inline fun <T> asked(work: () -> T): T =
    try {
        work()
    } catch (error: SourceException) {
        val status = if (error.problem == Problem.NotFound) HttpStatusCode.NotFound else HttpStatusCode.BadGateway
        throw HttpFailure(status, error.message.orEmpty())
    } catch (error: IOException) {
        throw HttpFailure(HttpStatusCode.BadGateway, "The source did not answer (${error.javaClass.simpleName})")
    }

private fun SourceState.toDto() =
    OwnSourceDto(
        id = account.id,
        kind = account.kind,
        name = account.name,
        address = account.address,
        username = account.username,
        folders = account.folders,
        needsLogin = needsLogin,
        scans = source?.scan != null,
        scanning = scanning,
        scanned = scanned,
        scanTotal = scanTotal,
        problem = problem,
        skippedFolders = skippedFolders,
        hasQueue = source?.queue != null,
    )

private fun SourceForm.toDto() = OwnAddingDto(busy, done, problem, plexPage, plexServers?.map { it.name })

private fun KeptState.toDto() = OwnKeptDto(lists.map { it.toDto() }, have, wanted, sizeText(bytes), whole, working, waiting?.name, problem)

private fun KeptProgress.toDto() = OwnKeptListDto(list.key.toString(), list.title, have, wanted, sizeText(bytes), whole, list.gone)
