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
package com.maxrave.media3.fork.addons

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.SimpleCache
import com.maxrave.common.Config.DOWNLOAD_CACHE
import com.maxrave.domain.fork.addons.AddonDownloads
import com.maxrave.domain.fork.addons.AddonPlayback
import com.maxrave.domain.fork.addons.AddonSettings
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
        single<AddonDownloads> { get<AddonSystem>().downloads }
        single<PhoneCopies> { PhoneCopies(get(), get<SimpleCache>(named(DOWNLOAD_CACHE)), get()) }
    }
