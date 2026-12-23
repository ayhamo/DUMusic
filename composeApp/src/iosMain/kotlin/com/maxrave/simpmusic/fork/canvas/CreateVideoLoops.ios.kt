package com.maxrave.simpmusic.fork.canvas

import com.maxrave.fork.canvas.VideoLoops

/** No loop maker on iOS yet: its rows stay hidden. */
actual fun createVideoLoops(): VideoLoops? = null
