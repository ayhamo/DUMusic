/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.domain.data.model.lyrics.LyricsOffset
import com.maxrave.domain.data.model.lyrics.LyricsOffsetTarget
import com.maxrave.domain.data.player.AudioOutputKind
import com.maxrave.domain.data.player.OutputRef
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.LyricsOffsetRepository
import com.maxrave.simpmusic.server.http.HttpFailure
import com.maxrave.simpmusic.server.http.decodeBody
import com.maxrave.simpmusic.server.http.postCommand
import com.maxrave.simpmusic.server.http.respondJson
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

@Serializable
internal data class LyricsSidesDto(val duets: Boolean)

/** An offset together with what it is for: all songs, the song [key], or the output [key] called [name]. */
@Serializable
internal data class LyricsOffsetDto(
    val of: String,
    val key: String,
    val name: String,
    val output: String,
    val offsetMs: Int,
)

internal fun LyricsOffset.toDto(): LyricsOffsetDto =
    when (val target = target) {
        LyricsOffsetTarget.AllSongs -> LyricsOffsetDto(ALL_SONGS, "", "", "", offsetMs)
        is LyricsOffsetTarget.Song -> LyricsOffsetDto(SONG, target.videoId, "", "", offsetMs)
        is LyricsOffsetTarget.Output -> LyricsOffsetDto(OUTPUT, target.output.key, target.output.name, target.output.kind.name, offsetMs)
    }

internal fun LyricsOffsetDto.target(): LyricsOffsetTarget =
    when (of) {
        ALL_SONGS -> LyricsOffsetTarget.AllSongs
        SONG -> LyricsOffsetTarget.Song(key)
        OUTPUT -> AudioOutputKind.entries.firstOrNull { it.name == output }?.let { LyricsOffsetTarget.Output(OutputRef(key, name, it)) }
        else -> null
    } ?: throw HttpFailure(HttpStatusCode.BadRequest, "Unknown lyrics offset")

private const val ALL_SONGS = "all"
private const val SONG = "song"
private const val OUTPUT = "output"
private const val OUTPUT_WAIT_MS = 1_000L

/**
 * The offsets that apply now, with the output's. The player forgets its output when nobody asks for it and looks it up anew
 * for the next who does, so it is held here until it is known.
 */
internal suspend fun offsetsNow(
    offsets: Flow<List<LyricsOffset>>,
    activeOutput: Flow<Any?>,
): List<LyricsOffset> =
    coroutineScope {
        val asking = launch(start = CoroutineStart.UNDISPATCHED) { activeOutput.collect {} }
        withTimeoutOrNull(OUTPUT_WAIT_MS) { activeOutput.first { it != null } }
        offsets.first().also { asking.cancel() }
    }

internal fun Route.forkLyricsRoutes(
    settings: DataStoreManager,
    offsets: LyricsOffsetRepository,
    activeOutput: Flow<Any?>,
) {
    route("/fork/lyrics") {
        get("/sides") { call.respondJson(LyricsSidesDto(settings.duetSides.first())) }
        // Asked for only while it can be seen: the system has to be asked which output is in use.
        get("/offsets") { call.respondJson(offsetsNow(offsets.offsets, activeOutput).map { it.toDto() }) }
        postCommand("/offset") { body ->
            val offset = body.decodeBody<LyricsOffsetDto>()
            offsets.set(offset.target(), offset.offsetMs)
        }
    }
}
