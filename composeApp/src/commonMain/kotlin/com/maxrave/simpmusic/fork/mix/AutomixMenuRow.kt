/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.maxrave.domain.fork.BestMix
import com.maxrave.domain.fork.automixOn
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.simpmusic.ui.component.ActionButton
import com.maxrave.simpmusic.ui.icon.Automix
import com.maxrave.simpmusic.ui.icon.SimpIcons
import org.koin.compose.koinInject
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.transition_open

/** The Automix overview in the playing song's menu, there while Automix is on. */
@Composable
fun AutomixMenuRow(
    onOpen: () -> Unit,
    settings: DataStoreManager = koinInject(),
) {
    val on by remember(settings) { settings.automixOn }.collectAsState(false)
    if (on && BestMix.sorter != null) ActionButton(icon = SimpIcons.Automix, text = Res.string.transition_open, onClick = onOpen)
}
