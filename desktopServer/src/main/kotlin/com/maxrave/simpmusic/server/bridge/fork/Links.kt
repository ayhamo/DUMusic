/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.bridge.fork

import kotlinx.serialization.Serializable
import org.simpmusic.fork.spotifyapp.LinkTarget
import org.simpmusic.fork.spotifyapp.MusicLinks
import org.simpmusic.fork.spotifyapp.open
import org.simpmusic.fork.spotifyapp.readMusicLink

/** The Spotify or Apple Music link in a text, or null. */
@Serializable
internal data class MusicLinkDto(val address: String?)

internal enum class LinkTargetKind { SONG, ALBUM, ARTIST, SONGS, NOT_FOUND, MISSING, UNSUPPORTED }

/** [id] is what to open, for SONGS the address of the list. [name] goes with SONGS and NOT_FOUND. */
@Serializable
internal data class LinkTargetDto(val kind: LinkTargetKind, val id: String = "", val name: String = "")

internal fun musicLinkIn(text: String) = MusicLinkDto(readMusicLink(text)?.address)

internal suspend fun MusicLinks.target(address: String): LinkTargetDto =
    when (val target = asked { open(address) }) {
        is LinkTarget.Song -> LinkTargetDto(LinkTargetKind.SONG, target.videoId)
        is LinkTarget.Album -> LinkTargetDto(LinkTargetKind.ALBUM, target.browseId)
        is LinkTarget.Artist -> LinkTargetDto(LinkTargetKind.ARTIST, target.channelId)
        is LinkTarget.Songs -> LinkTargetDto(LinkTargetKind.SONGS, target.link.address, target.name)
        is LinkTarget.NotFound -> LinkTargetDto(LinkTargetKind.NOT_FOUND, name = target.name)
        LinkTarget.Missing -> LinkTargetDto(LinkTargetKind.MISSING)
        LinkTarget.Unsupported -> LinkTargetDto(LinkTargetKind.UNSUPPORTED)
    }
