/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.plex

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The parts of a Plex Media Server's answers that are used: https://developer.plex.tv/pms/ */
@Serializable
internal class PlexAnswer(@SerialName("MediaContainer") val content: PlexContent)

@Serializable
internal class PlexContent(
    /** How many there are in all, when only a part was asked for. */
    val totalSize: Int? = null,
    /** The server's own name, which it wants to hear when songs go into a playlist. */
    val machineIdentifier: String? = null,
    @SerialName("Metadata") val items: List<PlexItem> = emptyList(),
    /** Libraries and genres. */
    @SerialName("Directory") val groups: List<PlexGroup> = emptyList(),
)

@Serializable
internal class PlexGroup(val key: String, val title: String = "", val type: String? = null)

/** A track (album is its parent, artist its grandparent), album, artist or playlist. */
@Serializable
internal class PlexItem(
    val ratingKey: String,
    val title: String = "",
    val type: String? = null,
    val parentRatingKey: String? = null,
    val parentTitle: String? = null,
    val grandparentRatingKey: String? = null,
    val grandparentTitle: String? = null,
    /** The track's own artist, when it isn't the album's. */
    val originalTitle: String? = null,
    val index: Int? = null,
    val parentIndex: Int? = null,
    val year: Int? = null,
    val parentYear: Int? = null,
    val duration: Long? = null,
    val thumb: String? = null,
    val parentThumb: String? = null,
    val composite: String? = null,
    val leafCount: Int? = null,
    /** Its place in the playlist it was asked for from. */
    val playlistItemID: String? = null,
    /** `true` or `1` for a playlist that Plex fills by rules. */
    val smart: String? = null,
    val childCount: Int? = null,
    val viewCount: Long? = null,
    val userRating: Double? = null,
    val lastViewedAt: Long? = null,
    val addedAt: Long? = null,
    @SerialName("Genre") val genres: List<PlexTag> = emptyList(),
    @SerialName("Media") val media: List<PlexMedia> = emptyList(),
)

@Serializable
internal class PlexTag(val tag: String)

@Serializable
internal class PlexMedia(val bitrate: Int? = null, val container: String? = null, @SerialName("Part") val parts: List<PlexPart> = emptyList())

@Serializable
internal class PlexPart(val key: String? = null, val size: Long? = null, val container: String? = null)
