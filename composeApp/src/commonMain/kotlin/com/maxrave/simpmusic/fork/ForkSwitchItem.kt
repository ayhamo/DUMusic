/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.fork.forkSwitch
import com.maxrave.domain.fork.setForkSwitch
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.simpmusic.ui.component.SettingItem
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** A settings row for one of our switches ([com.maxrave.domain.fork.ForkPrefs]). */
@Composable
fun ForkSwitchItem(
    key: String,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
) {
    val dataStoreManager = koinInject<DataStoreManager>()
    val scope = rememberCoroutineScope()
    val on by remember(key) { dataStoreManager.forkSwitch(key) }.collectAsStateWithLifecycle(initialValue = false)
    SettingItem(
        title = title,
        subtitle = subtitle,
        smallSubtitle = true,
        switch = on to { scope.launch { dataStoreManager.setForkSwitch(key, it) } },
        isEnable = enabled,
    )
}
