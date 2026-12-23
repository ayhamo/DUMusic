/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.simpmusic.fork.ownmusic.kept.AndroidConnection
import org.simpmusic.fork.sources.account.androidSecretCipher
import org.simpmusic.fork.sources.device.deviceMediaStore
import java.io.File

val ownMusicModule: Module = ownMusicModule {
    val context = androidContext()
    Platform(File(context.filesDir, "ownmusic"), androidSecretCipher(), deviceMediaStore(context), AndroidConnection(context)) {
        File(context.cacheDir, "owncovers").deleteRecursively() // Android Auto's, from OwnCoverProvider
    }
}
