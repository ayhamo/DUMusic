/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReadOnceTest {
    /**
     * One thread as the main thread: two readers that live on it start (car lights has several), then the
     * thread blocks for a setting. The first reader opens the file, the second is the one that takes the lock.
     */
    private fun starts(prepare: (DataStore<Preferences>) -> DataStore<Preferences>): Boolean {
        val folder = Files.createTempDirectory("settings")
        val main = Executors.newSingleThreadExecutor { Thread(it).apply { isDaemon = true } }
        val started =
            main.submit {
                val file = folder.resolve("settings.preferences_pb").toOkioPath()
                val store = prepare(PreferenceDataStoreFactory.createWithPath(produceFile = { file }))
                val scope = CoroutineScope(main.asCoroutineDispatcher())
                repeat(2) {
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { store.data.first() }
                    Thread.sleep(50)
                }
                runBlocking { store.data.first() }
            }
        return try {
            started.get(3, TimeUnit.SECONDS)
            true
        } catch (_: TimeoutException) {
            false
        } finally {
            main.shutdownNow()
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun theAppStartsWhenTheSettingsWereReadOnce() = repeat(20) { assertTrue(starts { it.readOnce() }) }

    @Test
    fun withoutItAReaderOnTheMainThreadHangsTheStart() = assertFalse(starts { it })
}
