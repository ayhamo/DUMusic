package com.maxrave.simpmusic.fork.canvas

import com.maxrave.data.io.getHomeFolderPath
import com.maxrave.fork.canvas.VideoLoops
import com.maxrave.fork.canvas.desktopVideoLoops
import java.io.File

actual fun createVideoLoops(): VideoLoops? = desktopVideoLoops(File(getHomeFolderPath(listOf(".simpmusic")), "video-loops"), DesktopPictureReader)
