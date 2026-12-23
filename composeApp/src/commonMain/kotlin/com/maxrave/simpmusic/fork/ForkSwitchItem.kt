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
