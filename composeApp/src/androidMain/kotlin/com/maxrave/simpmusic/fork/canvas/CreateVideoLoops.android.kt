/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.canvas

import android.content.Context
import com.maxrave.fork.canvas.VideoLoops
import com.maxrave.fork.canvas.androidVideoLoops
import org.koin.mp.KoinPlatform.getKoin

actual fun createVideoLoops(): VideoLoops? = androidVideoLoops(getKoin().get<Context>())
