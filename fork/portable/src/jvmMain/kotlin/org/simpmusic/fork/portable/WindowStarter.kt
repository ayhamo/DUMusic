/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
@file:JvmName("WindowStarter")

package org.simpmusic.fork.portable

import java.io.File
import java.io.RandomAccessFile
import java.lang.ProcessBuilder.Redirect
import kotlin.system.exitProcess
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Opens the window for the launcher of 2.10.0, which starts `app/runtime/bin/javaw.exe @app/java.args` and watches
 * that program: this one stays as long as the window and ends the way the window does.
 */
fun main(args: Array<String>) {
    val root = PortableFolder.current?.root ?: File(".")
    val code = runWindow(listOf(File(root, "app/DUMusic.exe").path) + args)
    if (code != 0) awaitEnd(File(root, "app/runtime/bin/DUMusic Server.exe"))
    exitProcess(code)
}

/**
 * After an error that launcher moves the app's folder away and gives up after five seconds, while the server may
 * still save. Windows lets nobody write to a program that is running.
 */
internal fun awaitEnd(
    program: File,
    patience: Duration = 25.seconds,
) {
    val start = TimeSource.Monotonic.markNow()
    while (program.exists() && start.elapsedNow() < patience) {
        if (runCatching { RandomAccessFile(program, "rw").close() }.isSuccess) return
        Thread.sleep(100)
    }
}

/** The window quits when its input ends, so also when this program is killed. */
internal fun runWindow(command: List<String>): Int =
    ProcessBuilder(command)
        .redirectOutput(Redirect.DISCARD)
        .redirectError(Redirect.DISCARD)
        .apply { environment()["DUMUSIC_STARTER"] = "1" }
        .start()
        .waitFor()
