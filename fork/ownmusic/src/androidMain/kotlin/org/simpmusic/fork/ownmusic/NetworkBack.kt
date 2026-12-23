package org.simpmusic.fork.ownmusic

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Emits when the phone gets a network or another one. Listens only while somebody collects. */
internal fun networkBack(context: Context): Flow<Unit> = callbackFlow {
    val networks = context.getSystemService(ConnectivityManager::class.java)
    // Android first tells of the network that is already there.
    val atStart = networks.activeNetwork
    val listener = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (network != atStart) trySend(Unit)
        }
    }
    networks.registerDefaultNetworkCallback(listener)
    awaitClose { networks.unregisterNetworkCallback(listener) }
}
