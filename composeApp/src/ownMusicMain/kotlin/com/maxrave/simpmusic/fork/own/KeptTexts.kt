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
package com.maxrave.simpmusic.fork.own

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.simpmusic.fork.ownmusic.kept.KeptProgress
import org.simpmusic.fork.ownmusic.kept.KeptState
import org.simpmusic.fork.ownmusic.kept.KeptWait
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.own_kept
import simpmusic.composeapp.generated.resources.own_kept_count
import simpmusic.composeapp.generated.resources.own_kept_gone
import simpmusic.composeapp.generated.resources.own_kept_info
import simpmusic.composeapp.generated.resources.own_kept_wait_network
import simpmusic.composeapp.generated.resources.own_kept_wait_offline
import simpmusic.composeapp.generated.resources.own_kept_wait_wifi

/** "12 of 40 songs, 340 MB", and what is in the way when the rest isn't coming. */
@Composable
internal fun KeptState.summary(): String {
    if (lists.isEmpty()) return stringResource(Res.string.own_kept_info)
    val count = stringResource(Res.string.own_kept_count, have, wanted, sizeText(bytes))
    val waiting = waiting
    val note = when {
        whole -> null
        waiting != null -> waiting.text()
        else -> problem
    }
    return listOfNotNull(count, note).joinToString(". ")
}

@Composable
internal fun KeptProgress.summary(): String {
    val count = stringResource(Res.string.own_kept_count, have, wanted, sizeText(bytes))
    return if (list.gone) "$count. ${stringResource(Res.string.own_kept_gone)}" else count
}

@Composable
private fun KeptWait.text(): String = stringResource(
    when (this) {
        KeptWait.Network -> Res.string.own_kept_wait_network
        KeptWait.Wifi -> Res.string.own_kept_wait_wifi
        KeptWait.OfflineMode -> Res.string.own_kept_wait_offline
    },
)

/** For Android's notification, which is made outside of a screen. */
suspend fun keptTitle(): String = getString(Res.string.own_kept)

suspend fun KeptState.keptNotificationText(): String = getString(Res.string.own_kept_count, have, wanted, sizeText(bytes))

internal fun sizeText(bytes: Long): String {
    val mb = bytes / 1_000_000
    return if (mb < 1000) "$mb MB" else "${mb / 1000}.${mb % 1000 / 100} GB"
}
