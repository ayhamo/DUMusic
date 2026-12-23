package com.maxrave.simpmusic.fork.canvas

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.maxrave.fork.canvas.CanvasSource
import com.maxrave.simpmusic.ui.component.DraggableItem
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.component.LyricsSheetHeader
import com.maxrave.simpmusic.ui.component.SheetSurface
import com.maxrave.simpmusic.ui.component.SurfaceDarkColors
import com.maxrave.simpmusic.ui.component.rememberDragDropState
import com.maxrave.simpmusic.ui.component.rememberSurfaceDarkColors
import com.maxrave.simpmusic.ui.icon.DragHandle
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.canvas_order
import simpmusic.composeapp.generated.resources.canvas_order_info

/** The canvas sources in the order they are asked: drag a handle to move one. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CanvasOrderSheet(
    order: List<CanvasSource>,
    onOrder: (List<CanvasSource>) -> Unit,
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

    CanvasSheet(title = stringResource(Res.string.canvas_order), onDismiss = onDismiss) { colors ->
        Text(
            text = stringResource(Res.string.canvas_order_info),
            style = typo().bodySmall,
            color = colors.subtitle,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
        )
        LazyColumn(state = listState) {
            itemsIndexed(rows, key = { _, source -> source.id }) { index, source ->
                DraggableItem(dragDropState = dragDropState, index = index, modifier = Modifier) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)) {
                        Icon(
                            imageVector = SimpIcons.DragHandle,
                            contentDescription = null,
                            tint = colors.subtitle,
                            modifier =
                                Modifier
                                    .pointerInput(source) {
                                        detectDragGestures(
                                            onDragStart = { start ->
                                                // The gesture reports from the handle; the drag state counts from the list's top.
                                                val top = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == source.id }?.offset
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
                        Text(text = source.label(), style = typo().titleSmall, color = colors.content, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            item(key = "end") { EndOfModalBottomSheet() }
        }
    }
}

/** A bottom sheet as the lyrics ones are: handle, title, close, then [content]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CanvasSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.(SurfaceDarkColors) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        contentColor = Color.Transparent,
        dragHandle = null,
        scrimColor = Color.Black.copy(alpha = .5f),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        SheetSurface {
            val colors = rememberSurfaceDarkColors()
            LyricsSheetHeader(
                title = title,
                colors = colors,
                onClose = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } },
            )
            Column { content(colors) }
        }
    }
}
