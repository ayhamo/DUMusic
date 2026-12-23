package org.simpmusic.fork.ownmusic

import kotlinx.coroutines.flow.flowOf
import org.koin.core.module.Module
import org.simpmusic.fork.ownmusic.kept.Link
import org.simpmusic.fork.sources.account.pcSecretCipher
import org.simpmusic.fork.sources.device.deviceFolders
import java.io.File

val ownMusicModule: Module = ownMusicModule {
    val folder = File(System.getProperty("user.home"), ".simpmusic/ownmusic")
    Platform(folder, pcSecretCipher(File(folder, "key")), deviceFolders, connection = { flowOf(Link.Free) })
}
