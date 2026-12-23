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
package org.simpmusic.fork.ownmusic

import com.maxrave.domain.data.entities.DownloadState
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.fork.OwnOnDevice
import com.maxrave.domain.utils.toSongEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.simpmusic.fork.ownmusic.kept.KeptMusic
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong

internal class OwnOnDeviceSongs(
    private val music: KeptMusic,
    private val sourceOf: suspend (SourceKey) -> MusicSource?,
) : OwnOnDevice {
    override val kept: Flow<List<SongEntity>> = combine(music.all, music.files) { lists, _ ->
        lists.flatMap { it.wanted }.distinctBy { it.key }.filter { music.has(it.key) }.map { it.here() }
    }

    override suspend fun find(id: String): SongEntity? {
        val key = SourceKey.parse(id) ?: return null
        if (music.has(key)) return music.all.value.firstNotNullOfOrNull { list -> list.songs.find { it.key == key } }?.here()
        val source = sourceOf(key)?.takeIf { it.info.kind == SourceKind.Device } ?: return null
        return try {
            source.song(key).here()
        } catch (_: SourceException) {
            null
        }
    }

    override suspend fun remove(id: String) {
        SourceKey.parse(id)?.let { music.remove(it) }
    }

    private fun SourceSong.here() = toTrack().toSongEntity().copy(downloadState = DownloadState.STATE_DOWNLOADED, downloadedAt = null)
}
