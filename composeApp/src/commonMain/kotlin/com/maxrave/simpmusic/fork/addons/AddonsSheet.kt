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
package com.maxrave.simpmusic.fork.addons

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.fork.addons.AddonRow
import com.maxrave.simpmusic.fork.canvas.CanvasSheet
import com.maxrave.simpmusic.ui.component.DragDropState
import com.maxrave.simpmusic.ui.component.DraggableItem
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.component.SurfaceDarkColors
import com.maxrave.simpmusic.ui.component.rememberDragDropState
import com.maxrave.simpmusic.ui.icon.DragHandle
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.addons_add
import simpmusic.composeapp.generated.resources.addons_add_again
import simpmusic.composeapp.generated.resources.addons_added
import simpmusic.composeapp.generated.resources.addons_address
import simpmusic.composeapp.generated.resources.addons_order_info
import simpmusic.composeapp.generated.resources.addons_yours

/** The user's addons in the order they are asked, and the field that adds one. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AddonsSheet(
    viewModel: AddonsViewModel,
    onDismiss: () -> Unit,
) {
    val addons by viewModel.addons.collectAsStateWithLifecycle()
    // Shown at once, ahead of the write: a dropped row would otherwise jump back for a moment.
    var rows by remember(addons) { mutableStateOf(addons) }
    var opened by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    // rememberDragDropState keeps its first lambda, so the current one is read through this.
    val move by rememberUpdatedState { from: Int, to: Int ->
        if (from in rows.indices) {
            rows = rows.toMutableList().apply { add(to.coerceAtMost(rows.lastIndex), removeAt(from)) }
            viewModel.setOrder(rows.map { it.id })
        }
    }
    val dragDropState = rememberDragDropState(listState) { from, to -> move(from, to) }

    CanvasSheet(title = stringResource(Res.string.addons_yours), onDismiss = onDismiss) { colors ->
        LazyColumn(state = listState, modifier = Modifier.imePadding()) {
            itemsIndexed(rows, key = { _, addon -> addon.id }) { index, addon ->
                DraggableItem(dragDropState = dragDropState, index = index, modifier = Modifier) {
                    AddonLine(
                        addon = addon,
                        state = stateText(addon, viewModel),
                        colors = colors,
                        onOpen = { opened = addon.id },
                        onSwitch = { viewModel.setEnabled(addon.id, it) },
                        handle = Modifier.dragHandle(addon.id, listState, dragDropState),
                    )
                }
            }
            if (rows.size > 1) {
                item(key = "order") {
                    Text(
                        text = stringResource(Res.string.addons_order_info),
                        style = typo().bodySmall,
                        color = colors.subtitle,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
            }
            item(key = "add") { AddField(viewModel, colors) }
            item(key = "end") { EndOfModalBottomSheet() }
        }
    }
    addons.find { it.id == opened }?.let { AddonSheet(addon = it, viewModel = viewModel, onDismiss = { opened = null }) }
}

@Composable
private fun AddonLine(
    addon: AddonRow,
    state: String?,
    colors: SurfaceDarkColors,
    onOpen: () -> Unit,
    onSwitch: (Boolean) -> Unit,
    handle: Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 12.dp, end = 20.dp, top = 5.dp, bottom = 5.dp),
    ) {
        Icon(imageVector = SimpIcons.DragHandle, contentDescription = null, tint = colors.subtitle, modifier = handle.size(40.dp).padding(8.dp))
        Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(text = addon.name, style = typo().titleSmall, color = colors.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = if (addon.usable) state ?: addon.host else stringResource(Res.string.addons_add_again),
                style = typo().bodySmall,
                color = colors.subtitle,
            )
        }
        Switch(checked = addon.enabled && addon.usable, onCheckedChange = onSwitch, enabled = addon.usable)
    }
}

@Composable
private fun AddField(
    viewModel: AddonsViewModel,
    colors: SurfaceDarkColors,
) {
    // Not saved with the screen's state: it holds the user's key.
    var address by remember { mutableStateOf("") }
    val adding by viewModel.adding.collectAsStateWithLifecycle()
    val working = adding == AddingAddon.Working
    LaunchedEffect(adding) { if (adding == AddingAddon.Added) address = "" }
    DisposableEffect(Unit) { onDispose { viewModel.forgetAdding() } }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        OutlinedTextField(
            value = address,
            onValueChange = {
                address = it
                viewModel.forgetAdding()
            },
            label = { Text(stringResource(Res.string.addons_address)) },
            singleLine = true,
            enabled = !working,
            colors =
                OutlinedTextFieldDefaults.colors(
                    focusedTextColor = colors.content,
                    unfocusedTextColor = colors.content,
                    focusedLabelColor = colors.subtitle,
                    unfocusedLabelColor = colors.subtitle,
                ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text =
                    when (val now = adding) {
                        is AddingAddon.Failed -> now.why.replaceFirstChar { it.uppercase() }
                        AddingAddon.Added -> stringResource(Res.string.addons_added)
                        else -> ""
                    },
                style = typo().bodySmall,
                color = colors.subtitle,
                modifier = Modifier.weight(1f),
            )
            if (working) {
                CircularProgressIndicator(modifier = Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
            } else {
                TextButton(onClick = { viewModel.add(address) }, enabled = address.isNotBlank()) { Text(stringResource(Res.string.addons_add), color = LocalContentColor.current) }
            }
        }
    }
}

private fun Modifier.dragHandle(
    key: String,
    list: LazyListState,
    drag: DragDropState,
) = pointerInput(key) {
    detectDragGestures(
        onDragStart = { start ->
            // The gesture reports from the handle; the drag state counts from the list's top.
            val top = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.offset
            if (top != null) drag.onDragStart(Offset(start.x, top + start.y))
        },
        onDrag = { change, amount ->
            change.consume()
            drag.onDrag(amount)
        },
        onDragEnd = { drag.onDragInterrupted(end = true) },
        onDragCancel = { drag.onDragInterrupted() },
    )
}
