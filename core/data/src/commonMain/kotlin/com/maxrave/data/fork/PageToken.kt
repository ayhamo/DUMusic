/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.utils.isEndlessQueueId

/** How every token of a YouTube Music page starts. The ones a queue gets start otherwise. */
private const val PAGE_TOKEN = "4qmFsg"

/**
 * Whether the next songs of [playlistId] come from its page and not from the queue YouTube makes: each takes only its own
 * tokens. A queue started on a playlist's page goes on with the page's token, and the page of a radio may have
 * the queue's, so who asks ([fromPlaylist]) doesn't settle it.
 */
internal fun continuesPage(
    playlistId: String,
    token: String,
    fromPlaylist: Boolean,
): Boolean = token.startsWith(PAGE_TOKEN) || (fromPlaylist && !playlistId.isEndlessQueueId())
