package com.maxrave.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/** Whether YouTube can be reached at all: without that, a song that fails says nothing about the song. */
internal suspend fun canReachYouTube(): Boolean =
    withContext(Dispatchers.IO) {
        try {
            Socket().use { it.connect(InetSocketAddress("music.youtube.com", 443), 3_000) }
            true
        } catch (_: IOException) {
            false
        }
    }
