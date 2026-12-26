/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.domain.repository.LocalPlaylistRepository
import com.maxrave.domain.repository.PlaylistRepository
import com.maxrave.simpmusic.server.bridge.PlayerBridge
import com.maxrave.simpmusic.server.bridge.fork.Spotify
import com.maxrave.simpmusic.server.bridge.fork.SpotifyAllowDto
import com.maxrave.simpmusic.server.bridge.fork.SpotifyChoiceDto
import com.maxrave.simpmusic.server.bridge.fork.SpotifyConnectDto
import com.maxrave.simpmusic.server.bridge.fork.SpotifyCorrectDto
import com.maxrave.simpmusic.server.bridge.fork.SpotifyFilesDto
import com.maxrave.simpmusic.server.bridge.fork.SpotifyPlayDto
import com.maxrave.simpmusic.server.bridge.fork.SpotifyUndoDto
import com.maxrave.simpmusic.server.http.decodeBody
import com.maxrave.simpmusic.server.http.listId
import com.maxrave.simpmusic.server.http.postCommand
import com.maxrave.simpmusic.server.http.respondJson
import com.maxrave.simpmusic.server.http.serverJson
import com.maxrave.simpmusic.server.route.ndjson
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.http.HttpRequestLifecycle
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondTextWriter
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

internal fun Route.spotifyRoutes(
    spotify: Spotify,
    player: PlayerBridge,
    playlists: PlaylistRepository,
    localPlaylists: LocalPlaylistRepository,
) {
    get("/fork/spotify/shown") { call.respondJson(spotify.shown.first()) }
    get("/fork/spotify/lists") { call.respondJson(spotify.playlists()) }
    get("/fork/spotify/mixes") { call.respondJson(spotify.mixes()) }
    route("/fork/spotify/list") {
        install(HttpRequestLifecycle) { cancelCallOnClose = true }
        get { call.respondLines(spotify.list(call.listId(), isLink = call.parameters["link"] == "true")) }
    }
    postCommand("/fork/spotify/play") { body -> player.playQueue(spotify.queue(body.decodeBody<SpotifyPlayDto>()), playlists, localPlaylists) }
    get("/fork/spotify/suggestions") { call.respondJson(spotify.suggestions(call.text("key"))) }
    get("/fork/spotify/search") { call.respondJson(spotify.search(call.text("query"))) }
    postCommand("/fork/spotify/correct") { body -> spotify.correct(body.decodeBody<SpotifyCorrectDto>()) }

    route("/fork/spotify/history") {
        install(HttpRequestLifecycle) { cancelCallOnClose = true }
        get { call.respondLines(spotify.history()) }
    }
    postCommand("/fork/spotify/history/import") { body -> spotify.import(body.decodeBody<SpotifyFilesDto>()) }
    postCommand("/fork/spotify/history/undo") { body -> spotify.undo(body.decodeBody<SpotifyUndoDto>()) }

    route("/fork/spotify/sync") {
        install(HttpRequestLifecycle) { cancelCallOnClose = true }
        get { call.respondLines(spotify.sync()) }
    }
    get("/fork/spotify/sync/client-id") { call.respondJson(spotify.isClientId(call.text("text"))) }
    post("/fork/spotify/sync/connect") { call.respondJson(spotify.connect(call.receiveText().decodeBody<SpotifyConnectDto>())) }
    postCommand("/fork/spotify/sync/stop-connecting") { spotify.stopConnecting() }
    postCommand("/fork/spotify/sync/disconnect") { spotify.disconnect() }
    get("/fork/spotify/sync/playlists") { call.respondJson(spotify.choices()) }
    post("/fork/spotify/sync/preview") { call.respondJson(spotify.preview(call.receiveText().decodeBody<SpotifyChoiceDto>())) }
    postCommand("/fork/spotify/sync/turn-on") { body -> spotify.turnOn(body.decodeBody<SpotifyChoiceDto>()) }
    postCommand("/fork/spotify/sync/turn-off") { spotify.turnOff() }
    postCommand("/fork/spotify/sync/now") { spotify.syncNow() }
    postCommand("/fork/spotify/sync/allow-removals") { body -> spotify.allowRemovals(body.decodeBody<SpotifyAllowDto>()) }
    postCommand("/fork/spotify/sync/start-over") { spotify.startOver() }
}

internal fun ApplicationCall.text(name: String): String = request.queryParameters[name].orEmpty()

/** A line for each value, until the page that reads them closes. */
private suspend inline fun <reified T> ApplicationCall.respondLines(values: Flow<T>) =
    respondTextWriter(ndjson) {
        merge(values.map { serverJson.encodeToString(it) }, stillHere).collect { line ->
            write(line)
            write("\n")
            flush()
        }
    }

/** Empty lines. The app closes a request it no longer reads only when the next line comes. */
private val stillHere: Flow<String> =
    flow {
        while (true) {
            delay(5_000)
            emit("")
        }
    }
