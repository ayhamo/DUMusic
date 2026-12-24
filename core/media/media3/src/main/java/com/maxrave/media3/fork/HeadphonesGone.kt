/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat

/** Calls [gone] when the headphones or the car disconnect. ExoPlayer pauses by itself then, but not a song that has no player yet. */
internal class HeadphonesGone(private val context: Context, private val gone: () -> Unit) : BroadcastReceiver() {
    init {
        ContextCompat.registerReceiver(context, this, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onReceive(context: Context, intent: Intent) = gone()

    fun release() = context.unregisterReceiver(this)
}
