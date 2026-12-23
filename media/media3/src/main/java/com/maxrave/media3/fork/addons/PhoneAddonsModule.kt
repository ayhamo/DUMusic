package com.maxrave.media3.fork.addons

import com.maxrave.domain.fork.addons.AddonSettings
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import org.simpmusic.fork.addonplay.AddonSystem
import org.simpmusic.fork.addonplay.phoneAddons

internal val phoneAddonsModule =
    module {
        single<AddonSystem> { phoneAddons(androidContext()) }
        single<AddonSettings> { get<AddonSystem>().settings }
    }
