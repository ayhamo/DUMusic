package com.maxrave.fork.canvas

import com.maxrave.ktorext.network.applyAppNetwork
import okhttp3.OkHttpClient
import java.io.File

fun desktopVideoLoops(
    folder: File,
    reader: PictureReader,
): VideoLoops = LoopMaker(folder, OkHttpClient.Builder().applyAppNetwork().build(), reader)
