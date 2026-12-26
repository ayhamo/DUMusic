/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.maxrave.ktorext.network.AppNetwork

/** Whether a song could be fetched now: "Downloaded music only" counts as offline. */
internal fun Context.isOnline(): Boolean {
    if (AppNetwork.current.offlineOnly) return false
    val manager = getSystemService(ConnectivityManager::class.java) ?: return true
    return manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}
