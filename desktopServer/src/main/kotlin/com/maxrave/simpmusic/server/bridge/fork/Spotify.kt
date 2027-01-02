/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.bridge.fork

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.simpmusic.server.bridge.PlayQueueDto
import com.maxrave.simpmusic.server.bridge.QueueKind
import com.maxrave.simpmusic.server.http.HttpFailure
import io.ktor.http.HttpStatusCode
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import org.simpmusic.fork.spotifyapp.Found
import org.simpmusic.fork.spotifyapp.HistoryPage
import org.simpmusic.fork.spotifyapp.HistoryState
import org.simpmusic.fork.spotifyapp.ListOutcome
import org.simpmusic.fork.spotifyapp.MusicLinks
import org.simpmusic.fork.spotifyapp.OpenedList
import org.simpmusic.fork.spotifyapp.OpenedListState
import org.simpmusic.fork.spotifyapp.SpotifyHistory
import org.simpmusic.fork.spotifyapp.SpotifyListInfo
import org.simpmusic.fork.spotifyapp.SpotifyLists
import org.simpmusic.fork.spotifyapp.SpotifyOptions
import org.simpmusic.fork.spotifyapp.SpotifyRow
import org.simpmusic.fork.spotifyapp.SpotifySync
import org.simpmusic.fork.spotifyapp.SpotifyTrouble
import org.simpmusic.fork.spotifyapp.SyncChoice
import org.simpmusic.fork.spotifyapp.SyncForecast
import org.simpmusic.fork.spotifyapp.SyncReport
import org.simpmusic.fork.spotifyapp.SyncState
import org.simpmusic.fork.spotifyapp.page
import org.simpmusic.fork.spotifyapp.shown

/** What of Spotify the app shows outside its own pages. */
@Serializable
internal data class SpotifyShownDto(val playlists: Boolean)

@Serializable
internal data class SpotifyListsDto(val lists: List<SpotifyCardDto>)

@Serializable
internal data class SpotifyCardDto(val id: String, val name: String, val owner: String?, val imageUrl: String?, val isLikedSongs: Boolean)

/** An opened list: [rows] holds only those that changed since the line before. */
@Serializable
internal data class SpotifyListDto(
    val count: Int,
    val playable: Int,
    val working: Boolean,
    val trouble: SpotifyTrouble.Kind?,
    val complete: Boolean,
    val rows: List<SpotifyRowDto>,
)

/** [shown] is Spotify's song as a row draws it, [track] what plays. */
@Serializable
internal data class SpotifyRowDto(
    val at: Int,
    val artists: String,
    val found: Found,
    val key: String?,
    val shown: Track,
    val track: Track?,
)

/** Plays the opened list [id], from [videoId] on. */
@Serializable
internal data class SpotifyPlayDto(val id: String, val name: String, val videoId: String?, val shuffle: Boolean)

@Serializable
internal data class SpotifySongsDto(val tracks: List<Track>)

@Serializable
internal data class SpotifyCorrectDto(val key: String, val track: Track?)

@Serializable
internal data class SpotifyHistoryDto(
    val reading: SpotifyReadingDto?,
    val undoing: Boolean,
    val outcome: HistoryState.Outcome?,
    val imports: List<SpotifyImportDto>,
    val songsToFind: Int,
    val unmatched: List<SpotifyUnmatchedDto>,
)

@Serializable
internal data class SpotifyReadingDto(val read: Int, val added: Int)

@Serializable
internal data class SpotifyImportDto(
    val id: Long,
    val startedAtMs: Long,
    val files: String,
    val added: Int,
    val alreadyThere: Int,
    val damagedFiles: List<String>,
    val counted: Int,
    val waiting: Int,
    val tooShort: Int,
)

@Serializable
internal data class SpotifyUnmatchedDto(val key: String, val title: String, val artists: String, val plays: Int, val guessId: String?)

@Serializable
internal data class SpotifyFilesDto(val paths: List<String>)

@Serializable
internal data class SpotifyUndoDto(val id: Long)

@Serializable
internal data class SpotifySyncDto(
    val redirectAddress: String,
    val account: String?,
    val connectionEnded: Boolean,
    val connecting: Boolean,
    val connectTrouble: SyncState.ConnectTrouble?,
    val choice: SpotifyChoiceDto,
    val running: Boolean,
    val report: SyncReport?,
)

@Serializable
internal data class SpotifyChoiceDto(
    val likes: Boolean,
    val allPlaylists: Boolean,
    val spotifyIds: Set<String>,
    val youtubeIds: Set<String>,
    val removals: Boolean,
)

@Serializable
internal data class SpotifyClientIdDto(val valid: Boolean)

@Serializable
internal data class SpotifyConnectDto(val clientId: String, val thanks: String)

/** Spotify's page to open in the browser; null when the connection stopped before it. */
@Serializable
internal data class SpotifySignInDto(val address: String?)

@Serializable
internal data class SpotifyChoicesDto(val onSpotify: List<SpotifyNamedDto>, val onYouTube: List<SpotifyNamedDto>)

@Serializable
internal data class SpotifyNamedDto(val id: String, val name: String)

@Serializable
internal data class SpotifyForecastDto(
    val likes: SpotifyLikesDto?,
    val joined: List<String>,
    val newOnYouTube: List<String>,
    val newOnSpotify: List<String>,
)

@Serializable
internal data class SpotifyLikesDto(val unreadable: Boolean, val onBoth: Int = 0, val onlySpotify: Int = 0, val onlyYouTube: Int = 0)

/** The removals [held] that were shown for the list [id], and that the user agrees to. */
@Serializable
internal data class SpotifyAllowDto(val id: String, val held: Set<String>)

/** Spotify for the app's pages. What fails on the way to Spotify or YouTube is an [HttpFailure] that says how. */
internal class Spotify(
    private val options: SpotifyOptions,
    private val lists: SpotifyLists,
    private val links: MusicLinks,
    private val history: SpotifyHistory,
    private val sync: SpotifySync,
) {
    /** The lists on the app's pages. */
    private val opened = CopyOnWriteArrayList<OpenedList>()
    private val corrections = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val previewing = AtomicReference<Job?>(null)

    val shown: Flow<SpotifyShownDto> = options.playlists.map(::SpotifyShownDto)
    val mixesShown: Flow<Boolean> = options.mixes

    suspend fun playlists() = asked { lists.playlists() }.toDto()

    suspend fun mixes() = if (options.mixes.first()) asked { lists.mixes() }.toDto() else SpotifyListsDto(emptyList())

    /** The list while its page is open. */
    fun list(id: String, isLink: Boolean): Flow<SpotifyListDto> =
        channelFlow {
            // Loaded again, it can be played on while the songs come anew.
            val list = OpenedList(id, isLink, lists, links, before = lastOpened(id)?.state?.value?.rows.orEmpty())
            opened += list
            try {
                launch { list.load() }
                list.state.collect(::send)
            } finally {
                opened -= list
            }
        }.conflate().changes()

    private fun lastOpened(id: String) = opened.lastOrNull { it.id == id }

    fun queue(request: SpotifyPlayDto): PlayQueueDto {
        val tracks = lastOpened(request.id)?.state?.value?.tracks().orEmpty()
        if (tracks.isEmpty()) throw HttpFailure(HttpStatusCode.Conflict, "No song of this list was found")
        val index = tracks.indexOfFirst { it.videoId == request.videoId }.coerceAtLeast(0)
        return PlayQueueDto(tracks, index, playlistId = null, request.name, QueueKind.PLAYLIST, continuation = null, request.shuffle)
    }

    suspend fun suggestions(key: String) = SpotifySongsDto(asked { lists.suggestions(key) })

    suspend fun search(query: String) = SpotifySongsDto(asked { lists.search(query) })

    suspend fun correct(choice: SpotifyCorrectDto) {
        asked { lists.correct(choice.key, choice.track) }
        opened.forEach { it.corrected(choice.key, choice.track) }
        corrections.tryEmit(Unit)
    }

    fun history(): Flow<SpotifyHistoryDto> = history.page(corrections).conflate().map { it.toDto() }

    fun import(files: SpotifyFilesDto) = history.import(files.paths)

    fun undo(import: SpotifyUndoDto) = history.undo(import.id)

    /** The first line is read anew, so that the page can start from the saved choice. */
    fun sync(): Flow<SpotifySyncDto> =
        flow {
            sync.refresh()
            emitAll(sync.state.map { it.toDto(sync.redirectAddress) })
        }

    fun isClientId(text: String) = SpotifyClientIdDto(sync.isClientId(text))

    /** Returns as soon as Spotify's page can be opened; the answer to it comes with [sync]. */
    suspend fun connect(request: SpotifyConnectDto): SpotifySignInDto {
        val address = CompletableDeferred<String>()
        sync.connect(request.clientId, request.thanks) { address.complete(it) }
        return SpotifySignInDto(withTimeoutOrNull(OPENS_WITHIN_MS) { address.await() })
    }

    fun stopConnecting() = sync.stopConnecting()

    fun disconnect() = sync.disconnect()

    suspend fun choices(): SpotifyChoicesDto {
        val playlists = asked { sync.playlists() }
        return SpotifyChoicesDto(playlists.onSpotify.map { SpotifyNamedDto(it.id, it.name) }, playlists.onYouTube.map { SpotifyNamedDto(it.id, it.name) })
    }

    /** Only the last one asked for counts: an older one that ended later would be the one that can be turned on. */
    suspend fun preview(choice: SpotifyChoiceDto): SpotifyForecastDto =
        supervisorScope {
            val forecast = async(start = CoroutineStart.LAZY) { sync.preview(choice.toChoice()) }
            previewing.getAndSet(forecast)?.cancelAndJoin()
            try {
                asked { forecast.await() }.toDto()
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
                throw HttpFailure(HttpStatusCode.Conflict, "Another choice is previewed now")
            }
        }

    suspend fun turnOn(choice: SpotifyChoiceDto) {
        if (!asked { sync.turnOn(choice.toChoice()) }) throw HttpFailure(HttpStatusCode.Conflict, "Preview this choice again before you turn it on")
    }

    fun turnOff() = sync.turnOff()

    fun syncNow() = sync.syncNow()

    fun allowRemovals(list: SpotifyAllowDto) = sync.allowRemovals(ListOutcome(list.id, heldRemovals = list.held.size, held = list.held))

    fun startOver() = sync.startOver()

    private companion object {
        const val OPENS_WITHIN_MS = 10_000L
    }
}

internal suspend fun <T> asked(ask: suspend () -> T): T =
    try {
        ask()
    } catch (e: SpotifyTrouble) {
        val status =
            when (e.kind) {
                SpotifyTrouble.Kind.SignedOut -> HttpStatusCode.Forbidden
                SpotifyTrouble.Kind.TooManyRequests -> HttpStatusCode.TooManyRequests
                SpotifyTrouble.Kind.Offline -> HttpStatusCode.ServiceUnavailable
                SpotifyTrouble.Kind.CutShort, SpotifyTrouble.Kind.Other -> HttpStatusCode.BadGateway
            }
        throw HttpFailure(status, e.kind.name)
    }

/** A list of thousands changes with every few songs that are found, so only what is new goes out. */
internal fun Flow<OpenedListState>.changes(): Flow<SpotifyListDto> =
    flow {
        var before = emptyList<SpotifyRow>()
        collect { state ->
            val rows = state.rows.withIndex().filter { (at, row) -> before.getOrNull(at) != row }.map { (at, row) -> row.toDto(at) }
            before = state.rows
            emit(SpotifyListDto(state.rows.size, state.playable, state.working, state.trouble, state.complete, rows))
        }
    }

private fun SpotifyRow.toDto(at: Int) = SpotifyRowDto(at, artists, found, key, shown(), track)

private fun List<SpotifyListInfo>.toDto() = SpotifyListsDto(map { SpotifyCardDto(it.id, it.name, it.owner, it.imageUrl, it.isLikedSongs) })

private fun HistoryPage.toDto() =
    SpotifyHistoryDto(
        reading = state.reading?.let { SpotifyReadingDto(it.read, it.added) },
        undoing = state.undoing != null,
        outcome = state.outcome,
        imports =
            state.imports.map {
                SpotifyImportDto(
                    it.id, it.startedAtMs, it.files, it.report.added, it.report.alreadyThere, it.report.damagedFiles,
                    it.counted, it.waiting, it.tooShort,
                )
            },
        songsToFind = state.songsToFind,
        unmatched = unmatched.map { SpotifyUnmatchedDto(it.key, it.title, it.artists, it.plays, it.guess?.videoId) },
    )

private fun SyncState.toDto(redirectAddress: String) =
    SpotifySyncDto(redirectAddress, account, connectionEnded, connecting, connectTrouble, choice.toDto(), running, report)

private fun SyncChoice.toDto() = SpotifyChoiceDto(likes, allPlaylists, spotifyIds, youtubeIds, removals)

private fun SpotifyChoiceDto.toChoice() = SyncChoice(likes, allPlaylists, spotifyIds, youtubeIds, removals)

private fun SyncForecast.toDto() =
    SpotifyForecastDto(
        likes =
            when (val likes = likes) {
                null -> null
                SyncForecast.Likes.Unreadable -> SpotifyLikesDto(unreadable = true)
                is SyncForecast.Likes.Count -> SpotifyLikesDto(unreadable = false, likes.onBoth, likes.onlySpotify, likes.onlyYouTube)
            },
        joined, newOnYouTube, newOnSpotify,
    )
