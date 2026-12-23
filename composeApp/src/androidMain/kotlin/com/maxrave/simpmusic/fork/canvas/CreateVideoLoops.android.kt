package com.maxrave.simpmusic.fork.canvas

import android.content.Context
import com.maxrave.fork.canvas.VideoLoops
import com.maxrave.fork.canvas.androidVideoLoops
import org.koin.mp.KoinPlatform.getKoin

actual fun createVideoLoops(): VideoLoops? = androidVideoLoops(getKoin().get<Context>())
