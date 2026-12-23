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
// Written for MusicFork in 2026 with code from SimpMusic.

package com.maxrave.simpmusic.fork

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.maxrave.domain.fork.PageSort
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.icon.Sort
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.fork_sort_original
import simpmusic.composeapp.generated.resources.fork_sort_reversed
import simpmusic.composeapp.generated.resources.fork_sort_title
import simpmusic.composeapp.generated.resources.fork_sort_title_reversed
import simpmusic.composeapp.generated.resources.sort_by

/** The local playlist page's "Sort by" pill, for the album and playlist pages. */
@Composable
fun PageSortButton(
    sort: PageSort,
    onSort: (PageSort) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            modifier =
                Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable { open = true }
                    .padding(vertical = 8.dp, horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(SimpIcons.Sort, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(6.dp))
            Text(
                text = stringResource(Res.string.sort_by) + ": " + stringResource(sort.label()),
                style = typo().bodySmall,
                color = Color.White,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            PageSort.entries.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(stringResource(choice.label()), style = typo().bodyMedium) },
                    onClick = {
                        open = false
                        onSort(choice)
                    },
                )
            }
        }
    }
}

private fun PageSort.label() =
    when (this) {
        PageSort.ORIGINAL -> Res.string.fork_sort_original
        PageSort.REVERSED -> Res.string.fork_sort_reversed
        PageSort.TITLE -> Res.string.fork_sort_title
        PageSort.TITLE_REVERSED -> Res.string.fork_sort_title_reversed
    }
