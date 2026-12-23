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
package org.simpmusic.fork.subsonic.error

import org.simpmusic.fork.subsonic.address.isTailscaleIpv4
import java.io.IOException

/**
 * Everything that can go wrong with a server, with a [message] that can be shown as it is.
 *
 * There is no `cause`: the network library's own exceptions quote the full address, login included.
 * [detail] names their types instead, which is enough for a log.
 */
sealed class SubsonicException(message: String, val detail: String? = null) : IOException(message) {
    // The address

    class InvalidAddress :
        SubsonicException("That isn't a server address. Try something like http://192.168.1.5:4533")

    class ServerNotFound(host: String, detail: String? = null) :
        SubsonicException("Can't find a server called $host. Check the address, or use the server's IP", detail)

    class NothingAnswered(host: String, detail: String? = null) :
        SubsonicException(
            "Nothing answered at that address. Check the address and port (Navidrome's is 4533), and that the server is running" +
                if (isTailscaleIpv4(host)) ", and that Tailscale is on" else "",
            detail,
        )

    class WrongPath :
        SubsonicException("No Navidrome at that address. Check the path: if it lives under one, add it (…/navidrome)")

    class NotSubsonic(detail: String? = null) :
        SubsonicException("Something answered at that address, but not Navidrome. Check the address and port", detail)

    /** The server, or a proxy in front of it, sends the request on to [target] (scheme, host and path only). */
    class Moved(val target: String) :
        SubsonicException("That address leads on to $target. If that is your server, use that address")

    // http and https

    class NoSecureConnection(detail: String? = null) :
        SubsonicException(
            "Couldn't make a secure (https) connection. If your server has no certificate, start the address with http://",
            detail,
        )

    class UntrustedCertificate(detail: String? = null) :
        SubsonicException("Couldn't make a secure (https) connection: this device doesn't trust the server's certificate", detail)

    class HttpsNeeded :
        SubsonicException("This server wants a secure connection. Start the address with https://")

    class PlainHttpBlocked(detail: String? = null) :
        SubsonicException("This version of the app can't use http. Update the app, or use the server's https:// address", detail)

    // The connection

    class Timeout(detail: String? = null) :
        SubsonicException("The server didn't answer in time. Check the address and port, and that you're on its network", detail)

    class ConnectionFailed(detail: String? = null) :
        SubsonicException("Couldn't connect", detail)

    class ServerFailure(val status: Int) :
        SubsonicException("The server had an error (HTTP $status). Try again in a moment")

    // The login

    /** In the server's own words when it has any ("Wrong username or password"). */
    class WrongLogin(message: String) : SubsonicException(message)

    class ApiKeyNotSupported :
        SubsonicException("This server doesn't accept API keys. Sign in with your username and password")

    class PasswordNotSupported :
        SubsonicException("This server doesn't accept a password from apps. Sign in with an API key")

    // Versions

    class ServerTooOld(val version: String?) :
        SubsonicException("The server is too old for this app${version?.let { " (it speaks version $it)" }.orEmpty()}. Update the server")

    class AppTooOld :
        SubsonicException("The server is too new for this app. Update the app")

    /** The server is fine but doesn't have the call [endpoint]. */
    class NotSupported(val endpoint: String) :
        SubsonicException("This server doesn't offer that ($endpoint)")

    // One request

    class NotAllowed(message: String) : SubsonicException(message)

    class NotFound(message: String) : SubsonicException(message)

    /** The server said no with a [code] that has no type of its own. */
    class Refused(val code: Int, message: String) : SubsonicException(message)

    /** The songs of a playlist aren't the ones the new order was made from, so nothing was changed. */
    class PlaylistChanged :
        SubsonicException("The playlist was changed somewhere else. Open it again and repeat the change")
}
