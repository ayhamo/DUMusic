package com.maxrave.fork.canvas

import android.content.Context
import com.maxrave.ktorext.network.applyAppNetwork
import okhttp3.OkHttpClient
import java.io.File

/** The loops sit in the cache folder, so Android may clear them when space runs out. */
fun androidVideoLoops(context: Context): VideoLoops =
    LoopMaker(File(context.cacheDir, "video-loops"), OkHttpClient.Builder().applyAppNetwork().build(), AndroidPictureReader)
