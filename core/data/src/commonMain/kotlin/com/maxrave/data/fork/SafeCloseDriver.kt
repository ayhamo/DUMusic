/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteException
import androidx.sqlite.SQLiteStatement
import com.maxrave.logger.Logger
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * [driver] with connections that are never closed under a query. Room closes all of them at once, also one a query is
 * reading on another thread, and SQLite then uses freed memory and ends the whole app. A backup being restored
 * closes the database while the app runs.
 *
 * Here a connection does one thing at a time. Closing waits for the call that is running, and what that query asks for
 * next fails. All connections together wait [longest] at most; one still busy then stays open.
 * Follows Prism's solution (GPL-3.0), changed for DUMusic, 2026.
 */
internal class SafeCloseDriver(
    private val driver: SQLiteDriver,
    private val longest: Duration = 3.seconds,
) : SQLiteDriver by driver {
    /** Counts from the first close that has to wait. */
    private val waitEnds by lazy { TimeSource.Monotonic.markNow() + longest }

    override fun open(fileName: String): SQLiteConnection = Connection(driver.open(fileName))

    private inner class Connection(
        private val connection: SQLiteConnection,
    ) : SQLiteConnection {
        private val busy = Mutex()

        /** Set before a close waits, so a query reading row after row stops at the next one. */
        @Volatile
        private var closing = false

        /** The wait ended with a query still running: nothing of this connection is closed any more. */
        @Volatile
        private var leftOpen = false

        fun <T> call(block: () -> T): T {
            if (!busy.tryLock()) runBlocking { busy.lock() }
            try {
                if (closing) throw SQLiteException("The database connection is closed")
                return block()
            } finally {
                busy.unlock()
            }
        }

        fun closeWhenIdle(close: () -> Unit) {
            if (leftOpen) return
            if (!busy.tryLock()) {
                // A connection has one user at a time, so this is another thread's query and the whole database is closing.
                closing = true
                var ours = false
                runBlocking {
                    withTimeoutOrNull(-waitEnds.elapsedNow()) {
                        busy.lock()
                        ours = true
                    }
                }
                if (!ours) {
                    leftOpen = true
                    Logger.w("SafeCloseDriver", "A query did not end in time, its connection stays open")
                    return
                }
            }
            try {
                close()
            } finally {
                busy.unlock()
            }
        }

        override fun inTransaction() = call { connection.inTransaction() }

        override fun prepare(sql: String): SQLiteStatement = call { Statement(this, connection.prepare(sql)) }

        override fun close() {
            closing = true
            closeWhenIdle { connection.close() }
        }
    }

    /** Every call spelled out: one left to `by statement` would go past the lock. */
    private class Statement(
        private val on: Connection,
        private val statement: SQLiteStatement,
    ) : SQLiteStatement {
        override fun bindBlob(index: Int, value: ByteArray) = on.call { statement.bindBlob(index, value) }

        override fun bindDouble(index: Int, value: Double) = on.call { statement.bindDouble(index, value) }

        override fun bindLong(index: Int, value: Long) = on.call { statement.bindLong(index, value) }

        override fun bindText(index: Int, value: String) = on.call { statement.bindText(index, value) }

        override fun bindNull(index: Int) = on.call { statement.bindNull(index) }

        override fun getBlob(index: Int) = on.call { statement.getBlob(index) }

        override fun getDouble(index: Int) = on.call { statement.getDouble(index) }

        override fun getLong(index: Int) = on.call { statement.getLong(index) }

        override fun getText(index: Int) = on.call { statement.getText(index) }

        override fun isNull(index: Int) = on.call { statement.isNull(index) }

        override fun getColumnCount() = on.call { statement.getColumnCount() }

        override fun getColumnName(index: Int) = on.call { statement.getColumnName(index) }

        override fun getColumnType(index: Int) = on.call { statement.getColumnType(index) }

        override fun step() = on.call { statement.step() }

        override fun reset() = on.call { statement.reset() }

        override fun clearBindings() = on.call { statement.clearBindings() }

        override fun close() = on.closeWhenIdle { statement.close() }
    }
}
