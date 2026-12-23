/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.store

import kotlinx.serialization.builtins.ListSerializer
import org.simpmusic.fork.spotify.sync.ListRecord
import org.simpmusic.fork.spotify.sync.PlaylistPair
import org.simpmusic.fork.spotify.sync.SyncSettings
import org.simpmusic.fork.spotify.sync.SyncStore
import org.simpmusic.fork.spotifyapp.SyncReport

/** What the sync remembers, and its last report. */
class SavedSync(private val notes: Notes) : SyncStore {
    override suspend fun settings() = notes.get("sync settings", SyncSettings.serializer()) ?: SyncSettings()

    override suspend fun save(settings: SyncSettings) = notes.put("sync settings", SyncSettings.serializer(), settings)

    override suspend fun list(id: String) = notes.get(LIST + id, ListRecord.serializer())

    override suspend fun save(id: String, record: ListRecord) = notes.put(LIST + id, ListRecord.serializer(), record)

    override suspend fun pairs() = notes.get(PAIRS, Pairs).orEmpty()

    override suspend fun save(pairs: List<PlaylistPair>) = notes.put(PAIRS, Pairs, pairs)

    override suspend fun forgetLists() {
        notes.removeAll(LIST)
        notes.remove(PAIRS, REPORT)
    }

    suspend fun report(): SyncReport? = notes.get(REPORT, SyncReport.serializer())

    suspend fun save(report: SyncReport) = notes.put(REPORT, SyncReport.serializer(), report)

    private companion object {
        const val LIST = "sync list "
        const val PAIRS = "sync pairs"
        const val REPORT = "sync report"
        val Pairs = ListSerializer(PlaylistPair.serializer())
    }
}
