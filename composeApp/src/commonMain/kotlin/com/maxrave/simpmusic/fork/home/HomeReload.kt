/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.home

/** Whose Home it is: the signed-in account, and the chip above the shelves ([chip] is null for none). */
internal data class HomeFeed(
    val account: HomeAccount,
    val chip: String?,
)

/** One Google sign-in holds several accounts; [pageId] and [authUser] tell them apart. */
internal data class HomeAccount(
    val cookie: String,
    val pageId: String,
    val authUser: Int,
) {
    override fun toString() = "HomeAccount" // the cookie stays out of logs
}
