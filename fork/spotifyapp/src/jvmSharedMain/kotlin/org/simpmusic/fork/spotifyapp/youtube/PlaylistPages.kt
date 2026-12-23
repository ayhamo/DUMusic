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
package org.simpmusic.fork.spotifyapp.youtube

import com.maxrave.kotlinytmusicscraper.models.MusicShelfRenderer
import com.maxrave.kotlinytmusicscraper.models.SectionListRenderer
import com.maxrave.kotlinytmusicscraper.models.getContinuation
import com.maxrave.kotlinytmusicscraper.models.response.BrowseResponse
import com.maxrave.kotlinytmusicscraper.parser.toSongItem
import org.simpmusic.fork.spotify.model.YouTubeArtist
import org.simpmusic.fork.spotify.model.YouTubeSong

/** One page of a list. [readable] is false when something on it wasn't understood, so that songs may be missing. */
internal class Page<T>(val items: List<T>, val next: String?, val readable: Boolean)

/** A song in a playlist. [setVideoId] tells its occurrences apart; the playlist's owner needs it to take one away. */
internal class PlaylistRow(val song: YouTubeSong, val setVideoId: String?)

/**
 * The first page of a playlist. SimpMusic's own reader goes on with the suggestions below a playlist once its songs end;
 * the sync must not take those for the user's songs, so this follows the songs' shelf only.
 */
internal fun BrowseResponse.firstRows(): Page<PlaylistRow> {
    val sections = songSections()
    val shelf = sections?.contents?.firstNotNullOfOrNull { it.musicPlaylistShelfRenderer }
    if (shelf == null) {
        // An empty playlist has its header but no songs.
        return Page(emptyList(), null, readable = sections != null && playlistHeader() != null)
    }
    val page = rows(shelf.contents.orEmpty(), shelf.continuations?.getContinuation())
    // The list may also go on where suggestions usually are. When it could, the header has to confirm the end.
    val couldGoOn = page.next == null && page.items.size >= FULL_PAGE && sections.continuations?.getContinuation() != null
    return if (couldGoOn && page.items.size !in headerNumbers()) Page(page.items, null, readable = false) else page
}

internal fun BrowseResponse.nextRows(): Page<PlaylistRow> {
    val appended = onResponseReceivedActions?.firstNotNullOfOrNull { it.appendContinuationItemsAction }
    if (appended != null) {
        return rows(appended.continuationItems.map { MusicShelfRenderer.Content(it.musicResponsiveListItemRenderer, null, it.continuationItemRenderer) }, null)
    }
    val shelf = continuationContents?.musicPlaylistShelfContinuation ?: return Page(emptyList(), null, readable = false)
    return rows(shelf.contents, shelf.continuations?.getContinuation())
}

/** Only the owner's page has the header to edit the playlist. */
internal fun BrowseResponse.isEditable(): Boolean =
    header?.musicEditablePlaylistDetailHeaderRenderer != null || headerSection()?.musicEditablePlaylistDetailHeaderRenderer != null

private fun rows(contents: List<MusicShelfRenderer.Content>, continuation: String?): Page<PlaylistRow> {
    val goesOn = contents.lastOrNull()?.takeIf { it.continuationItemRenderer != null }
    val next = goesOn?.continuationItemRenderer?.continuationEndpoint?.continuationCommand?.token ?: continuation
    val songs = if (goesOn == null) contents else contents.dropLast(1)
    val rows = songs.map { it.row() }
    return Page(rows.filterNotNull(), next, readable = null !in rows && (goesOn == null || next != null))
}

private fun MusicShelfRenderer.Content.row(): PlaylistRow? {
    val setVideoId = musicResponsiveListItemRenderer?.playlistItemData?.playlistSetVideoId
    val song = toSongItem()?.toYouTubeSong() ?: greyedOut() ?: return null
    return PlaylistRow(song, setVideoId)
}

/** A song that can't be played at the moment. It is in the list all the same: left out, it would look taken away. */
private fun MusicShelfRenderer.Content.greyedOut(): YouTubeSong? {
    val row = musicResponsiveListItemRenderer ?: return null
    val videoId = row.playlistItemData?.videoId?.ifEmpty { null } ?: return null
    fun column(index: Int) = row.flexColumns.getOrNull(index)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()?.text
    return YouTubeSong(
        videoId = videoId,
        title = column(0).orEmpty(),
        artists = listOfNotNull(column(1)).map { YouTubeArtist(it, null) },
        durationMs = 0,
    )
}

private fun BrowseResponse.songSections(): SectionListRenderer? =
    contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer
        ?: contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer

private fun BrowseResponse.headerSection(): SectionListRenderer.Content? =
    contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()

private fun BrowseResponse.playlistHeader(): Any? =
    header?.musicEditablePlaylistDetailHeaderRenderer ?: header?.musicDetailHeaderRenderer
        ?: headerSection()?.let { it.musicEditablePlaylistDetailHeaderRenderer ?: it.musicResponsiveHeaderRenderer }

/** Whether the header's count of songs is [rows]. Without any number only an empty list is sure: "No songs". */
internal fun BrowseResponse.countsRows(rows: Int): Boolean = headerNumbers().let { if (it.isEmpty()) rows == 0 else rows in it }

/** The numbers in the line with the count of songs, whatever its language. */
private fun BrowseResponse.headerNumbers(): Set<Int> {
    val section = headerSection()
    val responsive = section?.musicResponsiveHeaderRenderer
        ?: section?.musicEditablePlaylistDetailHeaderRenderer?.header?.musicResponsiveHeaderRenderer
        ?: header?.musicEditablePlaylistDetailHeaderRenderer?.header?.musicResponsiveHeaderRenderer
    val detail = header?.musicDetailHeaderRenderer ?: header?.musicEditablePlaylistDetailHeaderRenderer?.header?.musicDetailHeaderRenderer
    val runs = responsive?.secondSubtitle?.runs ?: detail?.secondSubtitle?.runs
    return runs.orEmpty().mapNotNullTo(HashSet()) { run -> run.text.filter(Char::isDigit).toIntOrNull() }
}

private const val FULL_PAGE = 100
