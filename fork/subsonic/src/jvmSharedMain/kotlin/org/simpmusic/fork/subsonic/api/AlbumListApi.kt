/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.http.Transport
import org.simpmusic.fork.subsonic.http.params
import org.simpmusic.fork.subsonic.model.Album

class AlbumListApi internal constructor(private val transport: Transport) {
    /** One page of albums; servers give at most 500 at a time. */
    suspend fun albums(type: AlbumListType, page: Page = Page(50)): List<Album> =
        transport.call(
            "getAlbumList2",
            params("type" to type.name, "size" to page.count, "offset" to page.offset) + type.params,
        ) { it.albumList2?.album.orEmpty() }
}
