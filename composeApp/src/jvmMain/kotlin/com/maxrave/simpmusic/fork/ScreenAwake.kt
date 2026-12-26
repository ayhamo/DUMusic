/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import com.sun.jna.Platform
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import java.awt.EventQueue
import java.awt.Frame
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.util.concurrent.Executors

/**
 * Keeps the screen on for the pages that ask for it, only while the main window can be seen. Windows only;
 * other systems keep their own timeout. The way to do it is from Metrolist's DisplayWakeLock.kt
 * (4b1b3e0be, 21d82f323), GPL-3.0.
 */
object ScreenAwake {
    // Windows ties the request to the thread that made it, so one thread makes and ends it. It also
    // ends with that thread, so a crash or an exit never leaves the screen on.
    private val thread by lazy {
        Executors.newSingleThreadExecutor { Thread(it, "screen-awake").apply { isDaemon = true } }
    }

    val hold = ScreenHold(::keepScreenOn)

    private fun keepScreenOn(on: Boolean) {
        if (!Platform.isWindows()) return
        val flags = if (on) WinBase.ES_CONTINUOUS or WinBase.ES_DISPLAY_REQUIRED else WinBase.ES_CONTINUOUS
        thread.execute { Kernel32.INSTANCE.SetThreadExecutionState(flags) }
    }

    /**
     * Follows [window] until the returned function is called. It listens to the window itself, because a
     * hidden window is not redrawn and its pages would let go of the screen too late.
     */
    fun follow(window: Frame): () -> Unit {
        fun update() {
            hold.windowSeen = window.isShowing && (window.extendedState and Frame.ICONIFIED) == 0
        }

        fun updateSoon() = EventQueue.invokeLater(::update)

        val states =
            object : WindowAdapter() {
                override fun windowOpened(event: WindowEvent) = updateSoon()

                override fun windowIconified(event: WindowEvent) = updateSoon()

                override fun windowDeiconified(event: WindowEvent) = updateSoon()
            }
        val visibility =
            object : ComponentAdapter() {
                override fun componentShown(event: ComponentEvent) = updateSoon()

                override fun componentHidden(event: ComponentEvent) = updateSoon()
            }
        window.addWindowListener(states)
        window.addComponentListener(visibility)
        update()
        return {
            window.removeWindowListener(states)
            window.removeComponentListener(visibility)
            hold.windowSeen = false
        }
    }
}

/** Decides when the screen is held: a page wants it and the window is seen. [set] hears only changes. */
class ScreenHold(
    private val set: (Boolean) -> Unit,
) {
    private var pages = 0
    private var held = false

    var windowSeen = false
        set(value) {
            field = value
            update()
        }

    fun add() {
        pages++
        update()
    }

    fun remove() {
        pages--
        update()
    }

    private fun update() {
        val wanted = windowSeen && pages > 0
        if (wanted == held) return
        held = wanted
        set(wanted)
    }
}
