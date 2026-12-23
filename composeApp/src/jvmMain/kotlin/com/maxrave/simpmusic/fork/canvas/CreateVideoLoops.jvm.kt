/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.canvas

import com.maxrave.data.io.getHomeFolderPath
import com.maxrave.fork.canvas.VideoLoops
import com.maxrave.fork.canvas.desktopVideoLoops
import java.io.File

actual fun createVideoLoops(): VideoLoops? = desktopVideoLoops(File(getHomeFolderPath(listOf(".simpmusic")), "video-loops"), DesktopPictureReader)
