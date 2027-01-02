/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.domain.data.model.metadata.Lyrics
import com.maxrave.domain.fork.addons.AddonAgent
import com.maxrave.domain.fork.addons.AddonDownloads
import com.maxrave.domain.fork.addons.AddonLimits
import com.maxrave.domain.fork.addons.AddonPlayback
import com.maxrave.domain.fork.addons.AddonRow
import com.maxrave.domain.fork.addons.AddonSettings
import com.maxrave.domain.fork.addons.MarkedExplicit
import com.maxrave.domain.fork.addons.SavingSong
import com.maxrave.domain.fork.addons.SongToSave
import com.maxrave.simpmusic.server.bridge.fork.downloadsFolder
import com.maxrave.simpmusic.server.http.ServerEvent
import com.maxrave.simpmusic.server.http.decodeBody
import com.maxrave.simpmusic.server.http.inBackground
import com.maxrave.simpmusic.server.http.postCommand
import com.maxrave.simpmusic.server.http.respondJson
import io.ktor.server.application.call
import io.ktor.server.request.receiveText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.merge
import kotlinx.serialization.Serializable

@Serializable
private data class AddonDto(
    val id: String,
    val name: String,
    val host: String,
    val enabled: Boolean,
    val quality: String?,
    val qualities: List<AddonQualityDto>,
    val agent: AddonAgent,
    val limits: AddonLimits,
    val usable: Boolean,
    val pause: AddonPauseDto?,
)

@Serializable
private data class AddonQualityDto(val value: String, val label: String)

@Serializable
private data class AddonPauseDto(val why: String, val minutes: Long)

/** [address] holds the user's key: it goes to the add-on and nowhere else. */
@Serializable
private class AddAddonDto(val address: String)

/** Why it did not work, in words to show, or null when it did. */
@Serializable
private data class AddonAnswerDto(val why: String?)

@Serializable
private data class AddonIdDto(val id: String)

@Serializable
private data class AddonOrderDto(val ids: List<String>)

@Serializable
private data class AddonSwitchDto(val id: String, val enabled: Boolean)

@Serializable
private data class SetAddonQualityDto(val id: String, val quality: String?)

@Serializable
private data class SetAddonAgentDto(val id: String, val agent: AddonAgent)

@Serializable
private data class SetAddonLimitsDto(val id: String, val limits: AddonLimits)

/** An add-on's id, "youtube", or null while the app chooses. */
@Serializable
private data class SongSourceDto(val source: String?)

@Serializable
private data class SavingDto(val offered: Boolean, val song: SavingSongDto?)

@Serializable
private data class SavingSongDto(val videoId: String, val step: String, val percent: Int?, val fileName: String?)

@Serializable
private data class SaveLosslessDto(
    val videoId: String,
    val title: String,
    val artists: List<String>,
    val album: String?,
    val durationSeconds: Int?,
    val coverUrl: String?,
    val lyrics: Lyrics?,
)

private fun AddonRow.toDto(settings: AddonSettings) =
    AddonDto(
        id = id,
        name = name,
        host = host,
        enabled = enabled,
        quality = quality,
        qualities = qualities.map { AddonQualityDto(it.value, it.label) },
        agent = agent,
        limits = limits,
        usable = usable,
        pause = settings.pause(id)?.let { AddonPauseDto(it.why, it.minutesLeft(System.currentTimeMillis())) },
    )

private fun SavingSong.toDto() =
    SavingSongDto(
        videoId = videoId,
        step =
            when (this) {
                is SavingSong.AskMobileData -> "ask_mobile_data"
                is SavingSong.Looking -> "looking"
                is SavingSong.Loading -> "loading"
                is SavingSong.Done -> "done"
                is SavingSong.Failed -> why.name.lowercase()
            },
        percent = (this as? SavingSong.Loading)?.percent,
        fileName = (this as? SavingSong.Done)?.fileName,
    )

internal fun addonsEvents(settings: AddonSettings, downloads: AddonDownloads): Flow<ServerEvent> =
    merge(settings.addons.tells("addons"), downloads.offered.tells("addons"), downloads.state.tells("addons"))

internal fun Route.addonsRoutes(
    scope: CoroutineScope,
    settings: AddonSettings,
    playback: AddonPlayback,
    downloads: AddonDownloads,
    marked: MarkedExplicit,
) = route("/fork/addons") {
    get { call.respondJson(settings.addons.value.map { it.toDto(settings) }) }
    post("/add") {
        call.respondJson(AddonAnswerDto(settings.add(call.receiveText().decodeBody<AddAddonDto>().address)))
    }
    post("/refresh") {
        call.respondJson(AddonAnswerDto(settings.refresh(call.receiveText().decodeBody<AddonIdDto>().id)))
    }
    postCommand("/order") { settings.setOrder(it.decodeBody<AddonOrderDto>().ids) }
    postCommand("/switch") { body -> body.decodeBody<AddonSwitchDto>().let { settings.setEnabled(it.id, it.enabled) } }
    postCommand("/quality") { body -> body.decodeBody<SetAddonQualityDto>().let { settings.setQuality(it.id, it.quality) } }
    postCommand("/agent") { body -> body.decodeBody<SetAddonAgentDto>().let { settings.setAgent(it.id, it.agent) } }
    postCommand("/limits") { body -> body.decodeBody<SetAddonLimitsDto>().let { settings.setLimits(it.id, it.limits) } }
    postCommand("/remove") { settings.remove(it.decodeBody<AddonIdDto>().id) }
    postCommand("/retry") { settings.retry(it.decodeBody<AddonIdDto>().id) }

    get("/source") { call.respondJson(SongSourceDto(playback.choice(call.request.queryParameters["videoId"].orEmpty()))) }
    // The add-ons are asked for as long as they take, and the player tells how it goes.
    postCommand("/source") { body ->
        val source = body.decodeBody<SongSourceDto>().source
        scope.inBackground("Choosing a song's source") { playback.choose(source) }
    }
    postCommand("/upgrade") { scope.inBackground("Upgrading a song") { playback.upgrade() } }

    get("/saving") { call.respondJson(SavingDto(downloads.offered.value, downloads.state.value?.toDto())) }
    postCommand("/save") { body ->
        val song = body.decodeBody<SaveLosslessDto>()
        downloads.save(
            SongToSave(
                videoId = song.videoId,
                title = song.title,
                artists = song.artists,
                album = song.album,
                durationSec = song.durationSeconds?.takeIf { it > 0 }?.toDouble(),
                coverUrl = song.coverUrl,
                lyrics = song.lyrics?.lines,
                folder = downloadsFolder(),
                explicit = marked.of(song.videoId),
            ),
        )
    }
    postCommand("/save/cancel") { downloads.cancel() }
}
