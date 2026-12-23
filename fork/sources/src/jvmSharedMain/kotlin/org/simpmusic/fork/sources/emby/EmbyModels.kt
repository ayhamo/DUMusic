/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
 */
package org.simpmusic.fork.sources.emby

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The parts of Emby's answers that are used: https://dev.emby.media/reference/RestAPI.html */
@Serializable
internal class EmbyLogin(@SerialName("AccessToken") val token: String, @SerialName("User") val user: EmbyUser)

@Serializable
internal class EmbyUser(@SerialName("Id") val id: String)

@Serializable
internal class EmbyList(
    @SerialName("Items") val items: List<EmbyItem> = emptyList(),
    @SerialName("TotalRecordCount") val total: Int? = null,
)

@Serializable
internal class EmbyItem(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String = "",
    @SerialName("Type") val type: String? = null,
    @SerialName("RunTimeTicks") val ticks: Long? = null,
    @SerialName("ArtistItems") val artists: List<EmbyArtist> = emptyList(),
    @SerialName("AlbumArtists") val albumArtists: List<EmbyArtist> = emptyList(),
    @SerialName("AlbumArtist") val albumArtist: String? = null,
    @SerialName("Album") val album: String? = null,
    @SerialName("AlbumId") val albumId: String? = null,
    @SerialName("AlbumPrimaryImageTag") val albumImageTag: String? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String> = emptyMap(),
    @SerialName("IndexNumber") val track: Int? = null,
    @SerialName("ParentIndexNumber") val disc: Int? = null,
    @SerialName("ProductionYear") val year: Int? = null,
    @SerialName("Genres") val genres: List<String> = emptyList(),
    @SerialName("DateCreated") val created: String? = null,
    @SerialName("ChildCount") val childCount: Int? = null,
    @SerialName("CanDelete") val canDelete: Boolean? = null,
    /** Its place in the playlist it was asked for from. */
    @SerialName("PlaylistItemId") val placeId: String? = null,
    @SerialName("MediaSources") val files: List<EmbyFile> = emptyList(),
    @SerialName("UserData") val userData: EmbyUserData? = null,
)

@Serializable
internal class EmbyArtist(@SerialName("Name") val name: String = "", @SerialName("Id") val id: String? = null)

@Serializable
internal class EmbyFile(
    @SerialName("Size") val size: Long? = null,
    @SerialName("Container") val container: String? = null,
    @SerialName("Bitrate") val bitRate: Int? = null,
    @SerialName("MediaStreams") val streams: List<EmbyStream> = emptyList(),
)

@Serializable
internal class EmbyStream(
    @SerialName("Type") val type: String? = null,
    @SerialName("BitDepth") val bitDepth: Int? = null,
    @SerialName("SampleRate") val sampleRate: Int? = null,
)

@Serializable
internal class EmbyUserData(
    @SerialName("IsFavorite") val favourite: Boolean = false,
    @SerialName("PlayCount") val playCount: Long? = null,
    @SerialName("LastPlayedDate") val lastPlayed: String? = null,
)
