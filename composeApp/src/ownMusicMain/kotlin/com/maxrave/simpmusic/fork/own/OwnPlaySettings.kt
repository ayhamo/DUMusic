/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.own

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.fork.OwnPrefs
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.simpmusic.Platform
import com.maxrave.simpmusic.fork.ForkSwitchItem
import com.maxrave.simpmusic.fork.canvas.CanvasSheet
import com.maxrave.simpmusic.getPlatform
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.component.SettingItem
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.simpmusic.fork.ownmusic.play.MobileQuality
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.own_ahead
import simpmusic.composeapp.generated.resources.own_ahead_info
import simpmusic.composeapp.generated.resources.own_continue
import simpmusic.composeapp.generated.resources.own_continue_info
import simpmusic.composeapp.generated.resources.own_quality
import simpmusic.composeapp.generated.resources.own_quality_info
import simpmusic.composeapp.generated.resources.own_quality_original
import simpmusic.composeapp.generated.resources.own_quality_rate

/** Settings: how songs come from the user's servers and folders. Only a phone has mobile data to spare. */
@Composable
internal fun OwnPlaySettings(hasServerQueue: Boolean) {
    ForkSwitchItem(
        key = OwnPrefs.LOAD_AHEAD,
        title = stringResource(Res.string.own_ahead),
        subtitle = stringResource(Res.string.own_ahead_info),
    )
    if (getPlatform() == Platform.Android) MobileQualityItem()
    if (hasServerQueue) {
        ForkSwitchItem(
            key = OwnPrefs.CONTINUE_ELSEWHERE,
            title = stringResource(Res.string.own_continue),
            subtitle = stringResource(Res.string.own_continue_info),
        )
    }
}

@Composable
private fun MobileQualityItem(settings: DataStoreManager = koinInject()) {
    val stored by remember { settings.getString(OwnPrefs.MOBILE_QUALITY) }.collectAsStateWithLifecycle(initialValue = null)
    val chosen = stored?.toIntOrNull()
    val scope = rememberCoroutineScope()
    var open by rememberSaveable { mutableStateOf(false) }
    SettingItem(title = stringResource(Res.string.own_quality), subtitle = qualityText(chosen), onClick = { open = true })
    if (!open) return
    CanvasSheet(title = stringResource(Res.string.own_quality), onDismiss = { open = false }) {
        (listOf(null) + MobileQuality.CHOICES).forEach { rate ->
            SettingItem(
                title = qualityText(rate),
                subtitle = if (rate == null) stringResource(Res.string.own_quality_info) else "",
                selected = rate == chosen,
                onClick = {
                    scope.launch { settings.putString(OwnPrefs.MOBILE_QUALITY, rate?.toString().orEmpty()) }
                    open = false
                },
            )
        }
        EndOfModalBottomSheet()
    }
}

@Composable
private fun qualityText(rate: Int?): String =
    if (rate == null) stringResource(Res.string.own_quality_original) else stringResource(Res.string.own_quality_rate, rate)
