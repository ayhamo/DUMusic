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
package com.maxrave.media3.fork.automix

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import fork.automix.plan.ForkV2Analysis
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The phone test's songs, in a debug build only: `<id>.flac` with its analysis `<id>.json` in the app's `files/automix`.
 * They play without an account; see fork/automix/phone-test.
 */
internal object AutomixTest {
    private var dir: File? = null

    /** Plays the two songs from the given second of the first. */
    var play: ((ids: List<String>, fromSec: Int) -> Unit)? = null
        private set

    fun install(context: Context, play: (ids: List<String>, fromSec: Int) -> Unit) {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        dir = File(context.filesDir, "automix")
        this.play = play
    }

    private fun file(id: String, type: String): File? = dir?.let { File(it, "$id.$type") }?.takeIf { it.name == "$id.$type" && it.isFile }

    fun uri(id: String): Uri? = file(id, "flac")?.let(Uri::fromFile)

    suspend fun analysis(id: String): ForkV2Analysis? =
        withContext(Dispatchers.IO) { file(id, "json")?.readText()?.let(ForkV2Analysis::fromJsonText) }
}

/** `adb shell am broadcast -n <app>/com.maxrave.media3.fork.automix.AutomixTestReceiver --ei from 100`; debug manifest only. */
class AutomixTestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ids = listOf(intent.getStringExtra("a") ?: "protoSongAA", intent.getStringExtra("b") ?: "protoSongBB")
        AutomixTest.play?.invoke(ids, intent.getIntExtra("from", 0))
    }
}
