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
package com.maxrave.data.repository

import com.maxrave.data.db.LyricsOffsetDao
import com.maxrave.domain.data.entities.LyricsOutputOffsetEntity
import com.maxrave.domain.data.entities.LyricsSongOffsetEntity
import com.maxrave.domain.data.model.lyrics.LyricsOffset
import com.maxrave.domain.data.model.lyrics.LyricsOffsetTarget
import com.maxrave.domain.data.player.AudioOutputKind
import com.maxrave.domain.data.player.OutputRef
import com.maxrave.domain.data.player.toRef
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.repository.LyricsOffsetRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal class LyricsOffsetRepositoryImpl(
    private val dao: LyricsOffsetDao,
    private val dataStoreManager: DataStoreManager,
    handler: MediaPlayerHandler,
) : LyricsOffsetRepository {
    private val current =
        CurrentLyricsOffsets(
            allSongs = dataStoreManager.lyricsOffsetMs,
            playingId = handler.nowPlayingState.map { it.songEntity?.videoId },
            songOffset = { dao.songOffset(it).map { saved -> saved ?: 0 } },
            outputOffsets = dao.outputOffsets().map { rows -> rows.associate { it.outputKey to it.offsetMs } },
            activeOutput = handler.player.activeOutput.map { it?.toRef() },
        )

    override val totalMs: Flow<Int> = current.totalMs.flowOn(Dispatchers.IO)

    override val offsets: Flow<List<LyricsOffset>> = current.offsets.flowOn(Dispatchers.IO)

    override suspend fun set(
        target: LyricsOffsetTarget,
        offsetMs: Int,
    ) = withContext(Dispatchers.IO) {
        when (target) {
            LyricsOffsetTarget.AllSongs -> dataStoreManager.setLyricsOffsetMs(offsetMs)
            is LyricsOffsetTarget.Song ->
                if (offsetMs == 0) dao.deleteSongOffset(target.videoId) else dao.saveSongOffset(LyricsSongOffsetEntity(target.videoId, offsetMs))
            is LyricsOffsetTarget.Output ->
                if (offsetMs == 0) {
                    dao.deleteOutputOffset(target.output.key)
                } else {
                    dao.saveOutputOffset(LyricsOutputOffsetEntity(target.output.key, offsetMs))
                }
        }
    }
}

/** Which offsets apply now. Only flows, so a test can run it without a database or a player. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class CurrentLyricsOffsets(
    allSongs: Flow<Int>,
    playingId: Flow<String?>,
    songOffset: (videoId: String) -> Flow<Int>,
    outputOffsets: Flow<Map<String, Int>>,
    activeOutput: Flow<OutputRef?>,
) {
    private val song: Flow<LyricsOffset?> =
        playingId.distinctUntilChanged().flatMapLatest { id ->
            if (id == null) flowOf(null) else songOffset(id).map { LyricsOffset(LyricsOffsetTarget.Song(id), it) }
        }

    private val output: Flow<OutputRef?> = activeOutput.map { it?.takeIf(OutputRef::canLag) }.distinctUntilChanged()

    /** The device in use is looked at only once one has an offset: on the PC, asking means polling the system. */
    private val outputMs: Flow<Int> =
        outputOffsets.distinctUntilChanged().flatMapLatest { saved ->
            if (saved.isEmpty()) flowOf(0) else output.map { saved[it?.key] ?: 0 }
        }

    val totalMs: Flow<Int> = combine(allSongs, song, outputMs) { all, song, output -> all + (song?.offsetMs ?: 0) + output }.distinctUntilChanged()

    val offsets: Flow<List<LyricsOffset>> =
        combine(allSongs, song, output, outputOffsets) { all, song, output, saved ->
            listOfNotNull(
                LyricsOffset(LyricsOffsetTarget.AllSongs, all),
                song,
                output?.let { LyricsOffset(LyricsOffsetTarget.Output(it), saved[it.key] ?: 0) },
            )
        }.distinctUntilChanged()
}

/** Bluetooth, and on the PC every named device: mpv doesn't say what kind one is. */
private fun OutputRef.canLag(): Boolean = kind == AudioOutputKind.BLUETOOTH || (kind == AudioOutputKind.OTHER && name.isNotBlank())
