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
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class SafeCloseDriverTest {
    private val inside = CountDownLatch(1)
    private val mayEnd = CountDownLatch(1)
    private val done = Collections.synchronizedList(mutableListOf<String>())

    /** An SQLite whose step ends when [mayEnd] says so. */
    private val slow =
        object : SQLiteDriver {
            override fun open(fileName: String): SQLiteConnection =
                fake { if (it == "prepare") statement else done.add("connection closed").let { } }
        }
    private val statement: SQLiteStatement =
        fake {
            if (it == "step") {
                inside.countDown()
                mayEnd.await()
                done += "query ended"
                true
            } else {
                done.add("statement closed").let { }
            }
        }

    private inline fun <reified T : Any> fake(crossinline answer: (String) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> answer(method.name) } as T

    @Test
    fun `closing waits for the running call and the query then fails`() {
        val connection = SafeCloseDriver(slow, 20.seconds).open("")
        val query = connection.prepare("")
        var after: Throwable? = null
        val reading =
            thread {
                query.step()
                after = runCatching { query.step() }.exceptionOrNull()
            }
        assertTrue(inside.await(10, TimeUnit.SECONDS))
        val closing =
            thread {
                query.close()
                connection.close()
            }
        closing.join(200)
        assertTrue(closing.isAlive && done.isEmpty())
        mayEnd.countDown()
        closing.join(10_000)
        reading.join(10_000)
        assertEquals(listOf("query ended", "statement closed", "connection closed"), done.toList())
        assertTrue(after is SQLiteException)
    }

    @Test
    fun `a query that doesn't end keeps its connection open`() {
        val connection = SafeCloseDriver(slow, 100.milliseconds).open("")
        val query = connection.prepare("")
        val reading = thread { query.step() }
        assertTrue(inside.await(10, TimeUnit.SECONDS))
        connection.close()
        query.close()
        mayEnd.countDown()
        reading.join(10_000)
        assertEquals(listOf("query ended"), done.toList())
    }

    @Test
    fun `a real database works through it`() {
        val connection = SafeCloseDriver(BundledSQLiteDriver()).open(":memory:")
        val query = connection.prepare("SELECT ?")
        query.bindText(1, "a")
        assertTrue(query.step())
        assertEquals("a", query.getText(0))
        query.close()
        connection.close()
    }
}
