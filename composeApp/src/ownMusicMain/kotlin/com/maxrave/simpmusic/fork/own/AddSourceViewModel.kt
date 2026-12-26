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
import org.simpmusic.fork.sources.account.SourceAccount

/** Adds a source or changes one, for as long as its sheet is there. */
class AddSourceViewModel(
    own: OwnSources,
    plex: PlexSignInFactory,
) : ViewModel() {
    val adding = AddSource(own, plex, viewModelScope)
    private var isOpen = false
    private var shownPage: String? = null

    /** Asked again when the phone was turned: what was typed and a sign-in under way stay then. */
    fun open(account: SourceAccount?) {
        if (isOpen && adding.form.value.replaces?.id == account?.id) return
        isOpen = true
        adding.open(account)
    }

    fun close() {
        isOpen = false
        adding.close()
    }

    /** Shows the page Plex wants its user to sign in on, and not again when the phone was turned. */
    fun showPlexPage(open: (String) -> Unit) {
        val page = adding.form.value.plexPage?.takeIf { it != shownPage } ?: return
        shownPage = page
        open(page)
    }
}
