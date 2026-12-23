/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay

import android.content.Context
import android.net.ConnectivityManager
import org.simpmusic.fork.sources.account.androidSecretCipher

/** The key never leaves Android's keystore, and the folder is left out of device backups. */
fun phoneAddons(context: Context): AddonSystem = AddonSystem(context.noBackupFilesDir, androidSecretCipher(), PhoneDecoders) {
    context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true
}
