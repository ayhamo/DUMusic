package org.simpmusic.fork.ownmusic

import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.simpmusic.fork.ownmusic.kept.AndroidConnection
import org.simpmusic.fork.sources.account.androidSecretCipher
import org.simpmusic.fork.sources.device.deviceMediaStore
import java.io.File

val ownMusicModule: Module = ownMusicModule {
    Platform(File(androidContext().filesDir, "ownmusic"), androidSecretCipher(), deviceMediaStore(androidContext()), AndroidConnection(androidContext()))
}
