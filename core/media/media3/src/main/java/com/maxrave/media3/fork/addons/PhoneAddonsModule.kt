/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork.addons

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.SimpleCache
import com.maxrave.common.Config.DOWNLOAD_CACHE
import com.maxrave.domain.fork.addons.AddonDownloads
import com.maxrave.domain.fork.addons.AddonPlayback
import com.maxrave.domain.fork.addons.AddonSettings
import com.maxrave.domain.fork.addons.MarkedExplicit
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.simpmusic.fork.addonplay.AddonSystem
import org.simpmusic.fork.addonplay.phoneAddons

@OptIn(UnstableApi::class)
internal val phoneAddonsModule =
    module {
        single<AddonSystem> { phoneAddons(androidContext()) }
        single<AddonSettings> { get<AddonSystem>().settings }
        single<AddonPlayback> { get<AddonSystem>().playback }
        single<MarkedExplicit> { MarkedExplicit(get()) { get() } }
        single<AddonDownloads> { get<AddonSystem>().downloads }
        single<PhoneCopies> { PhoneCopies(get(), get<SimpleCache>(named(DOWNLOAD_CACHE)), get(), get()) }
    }
