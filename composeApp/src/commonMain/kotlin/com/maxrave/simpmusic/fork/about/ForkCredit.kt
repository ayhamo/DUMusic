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

package com.maxrave.simpmusic.fork.about

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.fork_based_on
import simpmusic.composeapp.generated.resources.fork_modified

/** The credit SimpMusic's licence asks every fork to show. Don't remove it. */
@Composable
fun ForkCredit() {
    Text(
        text = stringResource(Res.string.fork_based_on),
        style = typo().titleSmall,
        modifier = Modifier.padding(top = 12.dp),
    )
    Text(
        text = stringResource(Res.string.fork_modified),
        style = typo().bodySmall,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 25.dp),
    )
}
