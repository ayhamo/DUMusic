package com.maxrave.simpmusic.fork.own

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.maxrave.simpmusic.ui.component.rememberSurfaceDarkColors
import com.maxrave.simpmusic.ui.theme.SheetTheme
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.cancel

/** Asks before something that can't be taken back. [action] is the button that does it. */
@Composable
internal fun OwnConfirm(
    title: String,
    text: String,
    action: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) = SheetTheme {
    val colors = rememberSurfaceDarkColors()
    AlertDialog(
        containerColor = colors.container,
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
            ) { Text(text = action, style = typo().labelSmall) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(text = stringResource(Res.string.cancel), style = typo().labelSmall) } },
        title = { Text(text = title, style = typo().titleSmall, color = colors.content) },
        text = { Text(text = text, style = typo().bodyMedium, color = colors.subtitle) },
    )
}
