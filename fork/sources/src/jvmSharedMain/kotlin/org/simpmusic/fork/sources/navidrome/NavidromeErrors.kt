/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
    is SubsonicException.PartialPlaylist,
    -> Problem.Server
    is SubsonicException.PlaylistChanged -> Problem.Changed
}
