/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.own

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.simpmusic.fork.ownmusic.AddSource
import org.simpmusic.fork.ownmusic.OwnSources
import org.simpmusic.fork.ownmusic.PlexSignInFactory

/** Adds a source or changes one, for as long as its sheet is there. */
class AddSourceViewModel(
    own: OwnSources,
    plex: PlexSignInFactory,
) : ViewModel() {
    val adding = AddSource(own, plex, viewModelScope)
}
