package com.simpmusic.media_jvm.fork.addons

import com.maxrave.domain.fork.addons.AddonSettings
import org.koin.dsl.module
import org.simpmusic.fork.addonplay.AddonSystem
import org.simpmusic.fork.addonplay.pcAddons
import java.io.File

internal val pcAddonsModule =
    module {
        single<AddonSystem> { pcAddons(File(System.getProperty("user.home"), ".simpmusic")) }
        single<AddonSettings> { get<AddonSystem>().settings }
    }
