/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.addons

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.simpmusic.ui.component.SettingGroup
import com.maxrave.simpmusic.ui.component.SettingItem
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.addons
import simpmusic.composeapp.generated.resources.addons_all_off
import simpmusic.composeapp.generated.resources.addons_atmos_info
import simpmusic.composeapp.generated.resources.addons_info
import simpmusic.composeapp.generated.resources.addons_yours
import simpmusic.composeapp.generated.resources.quality_atmos

/** Settings, "Addons". Nothing of it asks an addon anything until the user adds one. */
@Composable
fun AddonsSettingsGroup(viewModel: AddonsViewModel = koinViewModel()) {
    if (!viewModel.offered) return
    val addons by viewModel.addons.collectAsStateWithLifecycle()
    var showList by remember { mutableStateOf(false) }
    val on = addons.filter { it.enabled && it.usable }

    SettingGroup(title = stringResource(Res.string.addons)) {
        SettingItem(
            title = stringResource(Res.string.addons_yours),
            subtitle =
                when {
                    addons.isEmpty() -> stringResource(Res.string.addons_info)
                    on.isEmpty() -> stringResource(Res.string.addons_all_off)
                    else -> on.joinToString(", ") { it.name }
                },
            onClick = { showList = true },
        )
        // Not even looked for before there is an addon.
        if (on.isNotEmpty()) {
            val atmos by viewModel.atmos.collectAsStateWithLifecycle()
            atmos?.let {
                SettingItem(
                    title = stringResource(Res.string.quality_atmos),
                    subtitle = stringResource(Res.string.addons_atmos_info),
                    switch = it to { on -> viewModel.setAtmos(on) },
                )
            }
        }
    }
    if (showList) AddonsSheet(viewModel = viewModel, onDismiss = { showList = false })
}
