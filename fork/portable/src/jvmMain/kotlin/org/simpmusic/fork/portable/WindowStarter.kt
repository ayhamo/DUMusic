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
import java.lang.ProcessBuilder.Redirect
import kotlin.system.exitProcess

/**
 * Opens the window for the launcher of 2.10.0, which starts `app/runtime/bin/javaw.exe @app/java.args` and watches
 * that program: this one stays as long as the window and ends the way the window does.
 */
fun main(args: Array<String>) {
    val root = PortableFolder.current?.root ?: File(".")
    exitProcess(runWindow(listOf(File(root, "app/DUMusic.exe").path) + args))
}

/** The window quits when its input ends, so also when this program is killed. */
internal fun runWindow(command: List<String>): Int =
    ProcessBuilder(command)
        .redirectOutput(Redirect.DISCARD)
        .redirectError(Redirect.DISCARD)
        .apply { environment()["DUMUSIC_STARTER"] = "1" }
        .start()
        .waitFor()
