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
package org.simpmusic.fork.sources.model

import kotlinx.serialization.Serializable

/** A song as its source describes it. What the source doesn't say is null, never a made-up value. */
@Serializable
data class SourceSong(
    val key: SourceKey,
    val title: String,
    val artists: List<ArtistCredit> = emptyList(),
    val album: String? = null,
    val albumKey: SourceKey? = null,
    val albumArtist: String? = null,
    val track: Int? = null,
    val disc: Int? = null,
    val year: Int? = null,
    val genres: List<String> = emptyList(),
    val durationMs: Long? = null,
    /** For [org.simpmusic.fork.sources.MusicSource.cover]. */
    val cover: SourceKey? = null,
    val file: FileFacts = FileFacts(),
    /** ReplayGain in dB for this song, else for its album. */
    val replayGainDb: Double? = null,
    /** Null when the source has no favourites. */
    val favourite: Boolean? = null,
    val playCount: Long? = null,
    /** 1 to 5 stars, 0 for none yet; null when the source has no ratings. */
    val rating: Int? = null,
    /** When the source got it, or when the file last changed. */
    val addedAtMs: Long? = null,
)

/** An artist's name as a song or album credits it; [key] is null when the source has no page for them. */
@Serializable
data class ArtistCredit(val name: String, val key: SourceKey? = null)

/** The original file. [bitRate] is in kbit/s. */
@Serializable
data class FileFacts(
    val sizeBytes: Long? = null,
    /** The file name's ending, e.g. `flac`. */
    val extension: String? = null,
    val bitRate: Int? = null,
    val bitDepth: Int? = null,
    val sampleRate: Int? = null,
)

data class SourceAlbum(
    val key: SourceKey,
    val name: String,
    val artists: List<ArtistCredit> = emptyList(),
    val year: Int? = null,
    val songCount: Int? = null,
    val cover: SourceKey? = null,
    val favourite: Boolean? = null,
    val addedAtMs: Long? = null,
)

data class SourceArtist(
    val key: SourceKey,
    val name: String,
    val albumCount: Int? = null,
    val cover: SourceKey? = null,
    val favourite: Boolean? = null,
)

data class SourcePlaylist(
    val key: SourceKey,
    val name: String,
    val songCount: Int? = null,
    val cover: SourceKey? = null,
    /** Whether [org.simpmusic.fork.sources.PlaylistEditor] may change this one. */
    val editable: Boolean = false,
)

data class SourceGenre(val key: SourceKey, val name: String, val songCount: Int? = null)

/** An internet radio station. [streamUrl] is some other server's, so it never gets the source's login. */
data class SourceStation(val key: SourceKey, val name: String, val streamUrl: String, val cover: SourceKey? = null)

/** A queue saved on a server: [positionMs] inside the song at [index]. [savedBy] is the name of the app that did it. */
data class SavedPlace(
    val songs: List<SourceSong>,
    val index: Int,
    val positionMs: Long,
    val savedAtMs: Long? = null,
    val savedBy: String? = null,
)

/** An album with its songs in order (disc, then track). */
data class AlbumPage(val album: SourceAlbum, val songs: List<SourceSong>)

data class ArtistPage(val artist: SourceArtist, val albums: List<SourceAlbum>)

data class SearchHits(
    val songs: List<SourceSong> = emptyList(),
    val albums: List<SourceAlbum> = emptyList(),
    val artists: List<SourceArtist> = emptyList(),
)
