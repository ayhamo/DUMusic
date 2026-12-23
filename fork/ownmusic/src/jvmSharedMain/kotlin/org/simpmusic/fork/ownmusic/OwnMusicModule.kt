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
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.koin.core.module.Module
import org.koin.core.scope.Scope
import org.koin.dsl.module
import org.simpmusic.fork.ownmusic.kept.Connection
import org.simpmusic.fork.ownmusic.kept.FileFetcher
import org.simpmusic.fork.ownmusic.kept.KeptMusic
import org.simpmusic.fork.ownmusic.kept.KeptView
import org.simpmusic.fork.ownmusic.kept.keptGate
import org.simpmusic.fork.ownmusic.play.LoadAhead
import org.simpmusic.fork.ownmusic.play.MobileQuality
import org.simpmusic.fork.ownmusic.radio.OwnRadio
import org.simpmusic.fork.ownmusic.resume.AppPlayer
import org.simpmusic.fork.ownmusic.resume.ContinueElsewhere
import org.simpmusic.fork.ownmusic.resume.ContinueMemory
import org.simpmusic.fork.sources.DeviceSource
import org.simpmusic.fork.sources.Sources
import org.simpmusic.fork.sources.account.FileAccountStore
import org.simpmusic.fork.sources.account.SecretCipher
import org.simpmusic.fork.sources.media.LocationOpener
import java.io.File

/** What differs between a phone and a PC: where the app keeps its files, who guards the logins, the device's music, its network. */
internal class Platform(val folder: File, val cipher: SecretCipher, val device: DeviceSource, val connection: Connection, val forgetCovers: () -> Unit = {})

/** Nothing in it is made before something asks for it, and nothing uses the network before a source is added. */
internal fun ownMusicModule(platform: Scope.() -> Platform): Module = module {
    includes(ownServerModule)
    single { platform() }
    // No logging on this one: its requests hold logins.
    single { OwnHttp(OkHttpClient.Builder().applyAppNetwork().build()) }
    single {
        val here = get<Platform>()
        Sources(
            store = FileAccountStore(File(here.folder, "accounts.json"), here.cipher),
            folder = File(here.folder, "sources"),
            http = get<OwnHttp>().client,
            device = here.device,
        )
    }
    single { PlexSignInFactory(get()) }
    single { LocationOpener(get<OwnHttp>().client) }
    single { get<Sources>().let { sources -> OwnStreams(get(), onDevice = { get<KeptMusic>().song(it) ?: get<LoadAhead>().run { stop(it); song(it) } }, qualityOf = { get<MobileQuality>().of(it) }, radio = get(), offline = ::isOffline) { sources.of(it) } } }
    single { get<Sources>().let { sources -> OwnLibrary(KeptView(get(), ::isOffline)) { sources.of(it) } } }
    single { OwnSources(get(), get(), background(), onRemoved = { id ->
        get<KeptMusic>().removeSource(id)
        withContext(Dispatchers.IO) {
            get<LoadAhead>().clear()
            get<Platform>().forgetCovers()
        }
    }) }
    single {
        val here = get<Platform>()
        val sources = get<Sources>()
        KeptMusic(
            folder = File(here.folder, "kept"),
            fetcher = FileFetcher(get()),
            gate = keptGate(here.connection.link(), get<DataStoreManager>().forkSwitch(OwnPrefs.KEEP_ON_MOBILE), AppNetwork.settings.map { it.offlineOnly }),
            sourcesChanged = get<OwnSources>().version,
            scope = background(),
        ) { sources.of(it) }
    }
    single {
        val here = get<Platform>()
        MobileQuality(here.connection::link, get<DataStoreManager>().getString(OwnPrefs.MOBILE_QUALITY).map { it?.toIntOrNull() })
    }
    single {
        val here = get<Platform>()
        val sources = get<Sources>()
        val wanted = get<DataStoreManager>().forkSwitch(OwnPrefs.LOAD_AHEAD)
        LoadAhead(
            folder = File(here.folder, "ahead"),
            fetcher = FileFetcher(get()),
            scope = background(),
            isOn = { wanted.first() && !isOffline() },
            quality = { get<MobileQuality>().of(it) },
            isHere = { get<KeptMusic>().has(it) },
        ) { sources.of(it) }
    }
    single { get<Sources>().let { sources -> OwnRadio(get<OwnHttp>().client, ::isOffline) { sources.of(it) } } }
    single {
        val here = get<Platform>()
        val sources = get<Sources>()
        ContinueElsewhere(
            player = lazy { AppPlayer(get(), get()) },
            isOn = get<DataStoreManager>().forkSwitch(OwnPrefs.CONTINUE_ELSEWHERE),
            isOffline = ::isOffline,
            memory = ContinueMemory(File(here.folder, "continue.json")),
            scope = background(),
        ) { sources.all().mapNotNull { it.source } }
    }
    single<OwnOnDevice> { get<Sources>().let { sources -> OwnOnDeviceSongs(get()) { sources.of(it) } } }
    single { OwnBackground(get(), get(), AppNetwork.settings.map { it.offlineOnly }) }
    single { get<Sources>().let { sources -> OwnCovers(get(), onDevice = { get<KeptMusic>().cover(it) }) { sources.of(it) } } }
}

internal fun isOffline() = AppNetwork.current.offlineOnly

internal fun background() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** A type of its own, so it can't be mixed up with the app's other clients, some of which log. */
internal class OwnHttp(val client: OkHttpClient)
