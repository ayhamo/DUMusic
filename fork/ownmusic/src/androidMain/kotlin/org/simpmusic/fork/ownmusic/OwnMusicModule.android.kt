package org.simpmusic.fork.ownmusic

import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.simpmusic.fork.sources.account.androidSecretCipher
import org.simpmusic.fork.sources.device.deviceMediaStore
import java.io.File

val ownMusicModule: Module = ownMusicModule {
    val context = androidContext()
    Platform(File(context.filesDir, "ownmusic"), androidSecretCipher(), deviceMediaStore(context), networkBack(context))
}
