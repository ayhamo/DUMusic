/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.data.model.browse.artist.ArtistBrowse

/** The songs and albums on the artist's page: they tell artists of the same name apart. */
fun ArtistBrowse.knownTitles(): List<String> =
    songs?.results.orEmpty().map { it.title } +
        albums?.results.orEmpty().map { it.title } +
        singles?.results.orEmpty().map { it.title }
