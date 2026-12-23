/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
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
