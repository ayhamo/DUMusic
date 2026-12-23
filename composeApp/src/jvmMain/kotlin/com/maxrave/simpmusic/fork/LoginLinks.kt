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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import com.maxrave.simpmusic.WindowsProtocolRegistrar
import com.maxrave.simpmusic.expect.openUrl
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

/** Login pages that [content] opens go through [openUrl], which makes their link ours first. */
@Composable
fun LoginLinks(content: @Composable () -> Unit) {
    val system = LocalUriHandler.current
    val handler =
        remember(system) {
            object : UriHandler {
                override fun openUri(uri: String) {
                    if (loginScheme(uri) == null || !IS_WINDOWS) system.openUri(uri) else openUrl(uri)
                }
            }
        }
    CompositionLocalProvider(LocalUriHandler provides handler, content = content)
}

/**
 * On Windows a login page sends the user back by a link that only one app can hold, and an installed
 * SimpMusic may hold it. When [url] is such a page, the link becomes ours before [open] runs.
 */
internal fun withLoginLink(
    url: String,
    open: () -> Unit,
) {
    val scheme = loginScheme(url)
    if (scheme == null || !IS_WINDOWS) return open()
    // The registry is written by other programs, too slow for the window's own thread.
    thread(name = "login-link") {
        WindowsProtocolRegistrar.register(login = scheme)
        SwingUtilities.invokeLater { open() }
    }
}

/** The scheme the login page at [url] comes back on, null when it is no login page. */
internal fun loginScheme(url: String): String? =
    when {
        url.startsWith("https://www.last.fm/api/auth") -> "wordbyword"
        url.startsWith("https://discord.com/oauth2/authorize") -> "simpmusic"
        url.startsWith("https://libre.fm/api/auth") -> "simpmusic"
        else -> null
    }

private val IS_WINDOWS = System.getProperty("os.name", "").contains("Windows", ignoreCase = true)
