/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import kotlinx.coroutines.flow.Flow

enum class LinkService { Spotify, AppleMusic }

enum class LinkKind {
    Song,
    Album,
    Artist,
    Playlist,

    /** A shortened link; only its service knows where it leads. */
    Short,

    /** A page of the service that isn't music we can open, such as a podcast. */
    Other,
}

/** A Spotify or Apple Music link. Everything in it was checked, so it can be put into an address. */
data class MusicLink(
    /** Rebuilt from the checked parts, without what the sender's app added. */
    val address: String,
    val service: LinkService,
    val kind: LinkKind,
    val id: String = "",
    /** Apple's catalogue differs by country. */
    val country: String = "us",
)

/** What a link opens. */
sealed interface LinkTarget {
    data class Song(val videoId: String) : LinkTarget

    data class Album(val browseId: String) : LinkTarget

    data class Artist(val channelId: String) : LinkTarget

    /** Songs to show as a list, from [MusicLinks.songs]. */
    data class Songs(val link: MusicLink, val name: String) : LinkTarget

    /** YouTube Music has nothing that fits [name]. */
    data class NotFound(val name: String) : LinkTarget

    /** The link's page is gone or private. */
    data object Missing : LinkTarget

    data object Unsupported : LinkTarget
}

data class LinkedSongs(
    val rows: List<SpotifyRow>,
    /** False when the service shows only the beginning of the list. */
    val complete: Boolean,
)

/** Opens public Spotify and Apple Music links, without an account. Failures are a [SpotifyTrouble]. */
interface MusicLinks {
    suspend fun open(link: MusicLink): LinkTarget

    /** The rows, then again as their songs are found. */
    fun songs(link: MusicLink): Flow<LinkedSongs>
}

/** What the link with this [address] opens. */
suspend fun MusicLinks.open(address: String): LinkTarget = readMusicLink(address)?.let { open(it) } ?: LinkTarget.Unsupported

/**
 * The first Spotify or Apple Music link in [text], which other apps may share with words around it.
 *
 * Only https and exactly these hosts. The text comes from anywhere, so ids that look different are refused.
 */
fun readMusicLink(text: String): MusicLink? = text.take(LONGEST_TEXT).split(Space).firstNotNullOfOrNull(::readAddress)

private fun readAddress(word: String): MusicLink? {
    val address = word.trim { it in AroundLinks }
    if (!address.startsWith(HTTPS, ignoreCase = true)) return null
    val place = address.substring(HTTPS.length).substringBefore('#').substringBefore('?')
    val parameters = address.substringBefore('#').substringAfter('?', "")
    val path = place.substringAfter('/', "").split('/').filter { it.isNotEmpty() }
    return when (val host = place.substringBefore('/').lowercase()) {
        "open.spotify.com" -> spotify(path)
        "spotify.link", "spoti.fi" -> short(host, path)
        // The second only adds a jump to the listener's own country.
        "music.apple.com", "geo.music.apple.com" -> apple(path, parameters)
        else -> null
    }
}

private fun short(host: String, path: List<String>): MusicLink {
    val code = path.singleOrNull()?.takeIf(ShortCode::matches)
        ?: return MusicLink("$HTTPS$host/", LinkService.Spotify, LinkKind.Other)
    return MusicLink("$HTTPS$host/$code", LinkService.Spotify, LinkKind.Short)
}

/** `/track/ID`, also behind `/intl-de`, `/embed` and `/user/NAME`. */
private fun spotify(path: List<String>): MusicLink {
    var parts = path
    if (parts.firstOrNull()?.startsWith("intl-") == true) parts = parts.drop(1)
    if (parts.firstOrNull() == "embed") parts = parts.drop(1)
    if (parts.firstOrNull() == "user" && parts.getOrNull(2) == "playlist") parts = parts.drop(2)
    val word = parts.firstOrNull()
    val kind = SpotifyKinds[word]
    val id = parts.getOrNull(1)?.takeIf(SpotifyId::matches)
    if (kind == null || id == null) return MusicLink("https://open.spotify.com/", LinkService.Spotify, LinkKind.Other)
    return MusicLink("https://open.spotify.com/$word/$id", LinkService.Spotify, kind, id)
}

/** `/us/album/name/ID`; the country and the name may be missing. `?i=ID` on an album names one of its songs. */
private fun apple(path: List<String>, parameters: String): MusicLink {
    val country = path.firstOrNull()?.lowercase()?.takeIf(Country::matches)
    val parts = if (country == null) path else path.drop(1)
    val song = parameters.split('&').firstOrNull { it.startsWith("i=") }?.removePrefix("i=")
    val inAlbum = parts.firstOrNull() == "album" && song != null
    val word = if (inAlbum) "song" else parts.firstOrNull()
    val kind = AppleKinds[word]
    val id = (if (inAlbum) song else parts.drop(1).lastOrNull())
        ?.takeIf { (if (kind == LinkKind.Playlist) ApplePlaylistId else AppleId).matches(it) }
    if (kind == null || id == null) return MusicLink("https://music.apple.com/", LinkService.AppleMusic, LinkKind.Other)
    val place = country ?: "us"
    return MusicLink("https://music.apple.com/$place/$word/$id", LinkService.AppleMusic, kind, id, place)
}

private const val HTTPS = "https://"
private const val LONGEST_TEXT = 4_000
private const val AroundLinks = "\"'“”„«»<>()[]{},;.!"
private val Space = Regex("\\s+")
private val SpotifyKinds =
    mapOf("track" to LinkKind.Song, "album" to LinkKind.Album, "artist" to LinkKind.Artist, "playlist" to LinkKind.Playlist)
private val AppleKinds =
    mapOf("song" to LinkKind.Song, "album" to LinkKind.Album, "artist" to LinkKind.Artist, "playlist" to LinkKind.Playlist)
private val SpotifyId = Regex("[A-Za-z0-9]{22}")
private val AppleId = Regex("[0-9]{1,20}")
private val ApplePlaylistId = Regex("pl\\.[A-Za-z0-9-]{1,80}")
private val ShortCode = Regex("[A-Za-z0-9_-]{1,64}")
private val Country = Regex("[a-z]{2}")
