package com.maxrave.domain.fork

import com.maxrave.domain.data.entities.SongEntity
import kotlinx.coroutines.flow.Flow

/** The user's own songs that play without a network: the device's files and what is kept offline. */
interface OwnOnDevice {
    /** The kept songs; the device's own files aren't in it. Emits again when one comes or goes. */
    val kept: Flow<List<SongEntity>>

    /** Song [id], or null when it isn't on this device. */
    suspend fun find(id: String): SongEntity?

    /** Takes a kept song off this device. */
    suspend fun remove(id: String)
}
