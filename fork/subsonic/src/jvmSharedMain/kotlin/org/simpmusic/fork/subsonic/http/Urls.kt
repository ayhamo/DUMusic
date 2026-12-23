/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.http

import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import org.simpmusic.fork.subsonic.address.ServerAddress

internal fun ServerAddress.endpoint(name: String): String =
    URLBuilder(value).appendPathSegments("rest", name).buildString()

internal fun String.withParams(params: List<Param>): String =
    URLBuilder(this).apply { params.forEach { (name, value) -> parameters.append(name, value) } }.buildString()
