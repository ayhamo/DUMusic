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
package org.simpmusic.fork.sources.navidrome

import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.subsonic.error.SubsonicException

/** Runs [call] and gives fork-subsonic's failures as a [SourceException]; their messages are fit to be shown already. */
internal inline fun <T> translated(call: () -> T): T = try {
    call()
} catch (e: SubsonicException) {
    throw SourceException(problemOf(e), e.message.orEmpty(), e.detail)
}

internal fun problemOf(e: SubsonicException): Problem = when (e) {
    is SubsonicException.InvalidAddress,
    is SubsonicException.WrongPath,
    is SubsonicException.Moved,
    is SubsonicException.HttpsNeeded,
    -> Problem.Address
    is SubsonicException.ServerNotFound,
    is SubsonicException.NothingAnswered,
    is SubsonicException.NoSecureConnection,
    is SubsonicException.UntrustedCertificate,
    is SubsonicException.PlainHttpBlocked,
    is SubsonicException.Timeout,
    is SubsonicException.ConnectionFailed,
    -> Problem.Unreachable
    is SubsonicException.WrongLogin,
    is SubsonicException.ApiKeyNotSupported,
    is SubsonicException.PasswordNotSupported,
    -> Problem.Login
    is SubsonicException.NotAllowed -> Problem.NotAllowed
    is SubsonicException.NotFound -> Problem.NotFound
    is SubsonicException.NotSupported -> Problem.NotSupported
    is SubsonicException.NotSubsonic,
    is SubsonicException.ServerFailure,
    is SubsonicException.ServerTooOld,
    is SubsonicException.AppTooOld,
    is SubsonicException.Refused,
    -> Problem.Server
    is SubsonicException.PlaylistChanged -> Problem.Changed
}
