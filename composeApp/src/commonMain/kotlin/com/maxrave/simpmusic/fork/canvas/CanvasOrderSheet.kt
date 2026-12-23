package com.maxrave.simpmusic.fork.canvas

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import com.maxrave.fork.canvas.CanvasSource
import com.maxrave.simpmusic.fork.OrderSheet
import com.maxrave.simpmusic.ui.component.LyricsSheetHeader
import com.maxrave.simpmusic.ui.component.SheetSurface
import com.maxrave.simpmusic.ui.component.SurfaceDarkColors
import com.maxrave.simpmusic.ui.component.rememberSurfaceDarkColors
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.canvas_order
import simpmusic.composeapp.generated.resources.canvas_order_info

/** The canvas sources in the order they are asked. */
@Composable
internal fun CanvasOrderSheet(
    order: List<CanvasSource>,
    onOrder: (List<CanvasSource>) -> Unit,
    onDismiss: () -> Unit,
) = OrderSheet(
    title = stringResource(Res.string.canvas_order),
    info = stringResource(Res.string.canvas_order_info),
    order = order,
    id = { it.id },
    label = { it.label() },
    onOrder = onOrder,
    onDismiss = onDismiss,
)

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
