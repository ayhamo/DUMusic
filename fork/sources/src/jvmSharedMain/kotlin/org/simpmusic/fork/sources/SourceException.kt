/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources

import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import java.io.IOException

/**
 * What went wrong with a source, with a [message] that can be shown as it is.
 *
 * There is no `cause`: the network libraries' own exceptions quote addresses, and those can hold a
 * login. [detail] names their types instead, which is enough for a log. [status] is the HTTP status, when that was all.
 */
class SourceException(val problem: Problem, message: String, val detail: String? = null, val status: Int? = null) : IOException(message)

enum class Problem {
    /** What was typed isn't an address. */
    Address,

    /** No answer: wrong address, no network, server off, or no secure connection. */
    Unreachable,

    /** The login is wrong or no longer valid: sign in again. */
    Login,

    /** The app may not read the device's music. */
    Permission,

    /** This account may not do that. */
    NotAllowed,
    NotFound,

    /** Someone else changed it meanwhile, so nothing was done. */
    Changed,

    /** There is no room left on this device. */
    Space,

    /** Asked for something the source has declared it can't do. */
    NotSupported,

    /** The server answered, but with an error or with something that makes no sense. */
    Server,
}

/** The item [key] names, once it is sure that it is one of this source's and a [kind]. */
internal fun MusicSource.itemOf(key: SourceKey, kind: ItemKind): String {
    if (key.source != info.id || key.kind != kind) throw notFound(kind.name.lowercase())
    return key.item
}

internal fun notFound(what: String) = SourceException(Problem.NotFound, "That $what isn't there any more")

internal fun notSupported(what: String) = SourceException(Problem.NotSupported, "This source can't do that ($what)")
