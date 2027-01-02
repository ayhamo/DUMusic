/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import com.maxrave.domain.fork.OwnLoudness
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
import okhttp3.Protocol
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
    single { get<Platform>().connection }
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
    single { get<Sources>().let { sources -> OwnStreams(LocationOpener(get<OwnHttp>().client.forPlaying()), converted = get(), onDevice = { get<KeptMusic>().song(it) ?: get<LoadAhead>().song(it) }, onPlay = { get<LoadAhead>().stop(it) }, qualityOf = { get<MobileQuality>().of(it) }, radio = get(), offline = ::isOffline) { sources.of(it) } } }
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
            sourcesChanged = get<OwnSources>().versionAndScans,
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
    single<OwnLoudness> { get<Sources>().let { sources -> OwnSongLoudness(get<KeptMusic>()::about) { sources.of(it) } } }
    single { OwnBackground(get(), get(), AppNetwork.settings.map { it.offlineOnly }) }
    single { get<Sources>().let { sources -> OwnCovers(get(), onDevice = { get<KeptMusic>().cover(it) }) { sources.of(it) } } }
}

internal fun isOffline() = AppNetwork.current.offlineOnly

internal fun background() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** A type of its own, so it can't be mixed up with the app's other clients, some of which log. */
internal class OwnHttp(val client: OkHttpClient)

/**
 * For bytes a player reads. It stops asking a few seconds ahead, and over HTTP/2 OkHttp would then take up to
 * 16 MB of every open song into memory. Over HTTP/1.1 they stay with the server. Not for a converted song, which
 * can only be read through once.
 */
internal fun OkHttpClient.forPlaying(): OkHttpClient = newBuilder().protocols(listOf(Protocol.HTTP_1_1)).build()
