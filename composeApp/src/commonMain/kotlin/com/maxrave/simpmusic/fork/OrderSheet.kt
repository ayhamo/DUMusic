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

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.maxrave.simpmusic.fork.canvas.CanvasSheet
import com.maxrave.simpmusic.ui.component.DraggableItem
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.component.rememberDragDropState
import com.maxrave.simpmusic.ui.icon.DragHandle
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo

/** A list the user puts in order: drag a handle to move a row. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun <T> OrderSheet(
    title: String,
    info: String,
    order: List<T>,
    id: (T) -> String,
    label: @Composable (T) -> String,
    onOrder: (List<T>) -> Unit,
    onDismiss: () -> Unit,
) {
    // Shown at once, ahead of the write to settings: a dropped row would otherwise jump back for a moment.
    var rows by remember(order) { mutableStateOf(order) }
    val listState = rememberLazyListState()
    // rememberDragDropState keeps its first lambda, so the current one is read through this.
    val move by rememberUpdatedState { from: Int, to: Int ->
        if (from in rows.indices) {
            rows = rows.toMutableList().apply { add(to.coerceAtMost(rows.lastIndex), removeAt(from)) }
            onOrder(rows)
        }
    }
    val dragDropState = rememberDragDropState(listState) { from, to -> move(from, to) }

    CanvasSheet(title = title, onDismiss = onDismiss) { colors ->
        Text(
            text = info,
            style = typo().bodySmall,
            color = colors.subtitle,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
        )
        LazyColumn(state = listState) {
            itemsIndexed(rows, key = { _, row -> id(row) }) { index, row ->
                DraggableItem(dragDropState = dragDropState, index = index, modifier = Modifier) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)) {
                        Icon(
                            imageVector = SimpIcons.DragHandle,
                            contentDescription = null,
                            tint = colors.subtitle,
                            modifier =
                                Modifier
                                    .pointerInput(id(row)) {
                                        detectDragGestures(
                                            onDragStart = { start ->
                                                // The gesture reports from the handle; the drag state counts from the list's top.
                                                val top = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id(row) }?.offset
                                                if (top != null) dragDropState.onDragStart(Offset(start.x, top + start.y))
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                dragDropState.onDrag(amount)
                                            },
                                            onDragEnd = { dragDropState.onDragInterrupted(end = true) },
                                            onDragCancel = { dragDropState.onDragInterrupted() },
                                        )
                                    }.size(40.dp)
                                    .padding(8.dp),
                        )
                        Text(text = label(row), style = typo().titleSmall, color = colors.content, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            item(key = "end") { EndOfModalBottomSheet() }
        }
    }
}
