package org.simpmusic.fork.ownmusic

import com.maxrave.domain.fork.OwnOnDevice
import com.maxrave.domain.fork.OwnPrefs
import com.maxrave.domain.fork.forkSwitch
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.ktorext.network.AppNetwork
import com.maxrave.ktorext.network.applyAppNetwork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import okhttp3.OkHttpClient
import org.koin.core.module.Module
import org.koin.core.scope.Scope
import org.koin.dsl.module
import org.simpmusic.fork.sources.DeviceSource
import org.simpmusic.fork.sources.Sources
import org.simpmusic.fork.sources.account.FileAccountStore
import org.simpmusic.fork.sources.account.SecretCipher
import org.simpmusic.fork.sources.media.LocationOpener
import java.io.File

/** What differs between a phone and a PC: where the app keeps its files, who guards the logins, the device's music, its network. */
internal class Platform(val folder: File, val cipher: SecretCipher, val device: DeviceSource, val connection: Connection)

/** Nothing in it is made before something asks for it, and nothing uses the network before a source is added. */
internal fun ownMusicModule(platform: Scope.() -> Platform): Module = module {
    // No logging on this one: its requests hold logins.
    single { OwnHttp(OkHttpClient.Builder().applyAppNetwork().build()) }
    single {
        val here = platform()
        Sources(
            store = FileAccountStore(File(here.folder, "accounts.json"), here.cipher),
            folder = File(here.folder, "sources"),
            http = get<OwnHttp>().client,
            device = here.device,
        )
    }
    single { PlexSignInFactory(get()) }
    single { LocationOpener(get<OwnHttp>().client) }
    single { get<Sources>().let { sources -> OwnStreams(get()) { sources.of(it) } } }
    single { get<Sources>().let { sources -> OwnLibrary { sources.of(it) } } }
    single { OwnSources(get(), get(), CoroutineScope(SupervisorJob() + Dispatchers.Default)) }
    single { get<Sources>().let { sources -> OwnCovers(get()) { sources.of(it) } } }
}

private fun isOffline() = AppNetwork.current.offlineOnly

private fun background() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** A type of its own, so it can't be mixed up with the app's other clients, some of which log. */
internal class OwnHttp(val client: OkHttpClient)
