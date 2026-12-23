/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic.kept

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Mobile data counts as metered, and so does a Wi-Fi the user marked that way. */
internal class AndroidConnection(private val context: Context) : Connection {
    override fun link(): Flow<Link> = callbackFlow {
        val system = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                trySend(if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) Link.Free else Link.Metered)
            }

            override fun onLost(network: Network) {
                trySend(Link.None)
            }
        }
        // Without a network the callback says nothing at all.
        if (system.activeNetwork == null) trySend(Link.None)
        system.registerDefaultNetworkCallback(callback)
        awaitClose { system.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()
}
