package com.maxrave.simpmusic.fork.addons

import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** `AddonSettings` itself comes from the platform's player module, and is missing where addons aren't offered. */
val addonsModule =
    module {
        viewModel { AddonsViewModel(getOrNull()) }
    }
