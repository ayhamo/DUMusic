/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import android.content.Context
import com.maxrave.ktorext.network.applyAppNetwork
import okhttp3.OkHttpClient
import java.io.File

/** The loops sit in the cache folder, so Android may clear them when space runs out. */
fun androidVideoLoops(context: Context): VideoLoops =
    LoopMaker(File(context.cacheDir, "video-loops"), OkHttpClient.Builder().applyAppNetwork().build(), AndroidPictureReader)
