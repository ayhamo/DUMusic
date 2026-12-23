/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.addons

import com.maxrave.domain.fork.addons.AddonDownloads
import com.maxrave.domain.fork.addons.AddonPlayback
import com.maxrave.domain.fork.addons.AddonSettings
import org.koin.dsl.module
import org.simpmusic.fork.addonplay.AddonSystem
import org.simpmusic.fork.addonplay.pcAddons
import java.io.File

internal val pcAddonsModule =
    module {
        single<AddonSystem> { pcAddons(File(System.getProperty("user.home"), ".simpmusic")) }
        single<AddonSettings> { get<AddonSystem>().settings }
        single<AddonPlayback> { get<AddonSystem>().playback }
        single<AddonDownloads> { get<AddonSystem>().downloads }
        single<PcCopies> { PcCopies(get(), get()) }
    }
