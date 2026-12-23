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
package org.simpmusic.fork.sources.jellyfin

import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.LyricDto
import org.jellyfin.sdk.model.api.LyricLine
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.NameGuidPair
import org.simpmusic.fork.sources.model.ArtistCredit
import org.simpmusic.fork.sources.model.FileFacts
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Lyrics
import org.simpmusic.fork.sources.model.LyricsLine
import org.simpmusic.fork.sources.model.LyricsWord
import org.simpmusic.fork.sources.model.SourceAlbum
import org.simpmusic.fork.sources.model.SourceArtist
import org.simpmusic.fork.sources.model.SourceGenre
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourcePlaylist
import org.simpmusic.fork.sources.model.SourceSong
import java.time.LocalDateTime
import java.time.ZoneId

/** Jellyfin's items as this module's. */
internal class JellyfinItems(private val source: String) {
    fun song(item: BaseItemDto): SourceSong {
        val file = item.mediaSources?.firstOrNull()
        val sound = file?.mediaStreams?.firstOrNull { it.type == MediaStreamType.AUDIO }
        return SourceSong(
            key = key(ItemKind.Song, item.id.toString()),
            title = item.name.orEmpty(),
            artists = credits(item.artistItems, item.artists),
            album = item.album,
            albumKey = item.albumId?.let { key(ItemKind.Album, it.toString()) },
            albumArtist = item.albumArtist,
            track = item.indexNumber,
            disc = item.parentIndexNumber,
            year = item.productionYear,
            genres = item.genres.orEmpty(),
            durationMs = item.runTimeTicks?.toMs(),
            cover = cover(item),
            file = FileFacts(
                sizeBytes = file?.size,
                extension = file?.container?.substringBefore(',')?.lowercase(),
                bitRate = file?.bitrate?.div(1000),
                bitDepth = sound?.bitDepth,
                sampleRate = sound?.sampleRate,
            ),
            replayGainDb = item.normalizationGain?.toDouble(),
            favourite = item.userData?.isFavorite,
            playCount = item.userData?.playCount?.toLong(),
            addedAtMs = item.dateCreated?.toEpochMs(),
        )
    }

    fun album(item: BaseItemDto) = SourceAlbum(
        key = key(ItemKind.Album, item.id.toString()),
        name = item.name.orEmpty(),
        artists = credits(item.albumArtists, listOfNotNull(item.albumArtist)),
        year = item.productionYear,
        songCount = item.songCount ?: item.childCount,
        cover = cover(item),
        favourite = item.userData?.isFavorite,
        addedAtMs = item.dateCreated?.toEpochMs(),
    )

    fun artist(item: BaseItemDto) = SourceArtist(
        key(ItemKind.Artist, item.id.toString()), item.name.orEmpty(), item.albumCount, cover(item), item.userData?.isFavorite,
    )

    fun playlist(item: BaseItemDto) =
        SourcePlaylist(key(ItemKind.Playlist, item.id.toString()), item.name.orEmpty(), item.childCount, cover(item), editable = item.canDelete == true)

    fun genre(item: BaseItemDto) = SourceGenre(key(ItemKind.Genre, item.id.toString()), item.name.orEmpty(), item.songCount)

    fun lyrics(lyrics: LyricDto): Lyrics? {
        val lines = lyrics.lyrics.mapIndexed { i, line -> line(line, lyrics.lyrics.getOrNull(i + 1)?.start) }
        return if (lines.all { it.text.isBlank() }) null else Lyrics(lines, synced = lines.any { it.startMs != null })
    }

    /** Word times name a range of the line's text; what isn't in it any more is left out. */
    private fun line(line: LyricLine, next: Long?): LyricsLine {
        val words = line.cues.orEmpty().mapNotNull { cue ->
            val end = cue.endPosition.coerceAtMost(line.text.length)
            if (cue.position !in 0 until end) null else LyricsWord(cue.start.toMs(), cue.end?.toMs(), line.text.substring(cue.position, end))
        }
        return LyricsLine(line.start?.toMs(), line.text, next?.toMs(), words)
    }

    /** `<item>/<tag>`: the tag changes with the picture. Songs mostly show their album's. */
    private fun cover(item: BaseItemDto): SourceKey? {
        val own = item.imageTags?.get(ImageType.PRIMARY)?.let { "${item.id}/$it" }
        val picture = own ?: item.albumPrimaryImageTag?.let { tag -> item.albumId?.let { "$it/$tag" } }
        return picture?.let { key(ItemKind.Cover, it) }
    }

    private fun credits(artists: List<NameGuidPair>?, names: List<String>?): List<ArtistCredit> =
        artists.orEmpty().map { ArtistCredit(it.name.orEmpty(), key(ItemKind.Artist, it.id.toString())) }
            .ifEmpty { names.orEmpty().map { ArtistCredit(it) } }

    private fun key(kind: ItemKind, id: String) = SourceKey(source, kind, id)

    /** Jellyfin counts in 100 nanoseconds. */
    private fun Long.toMs() = this / 10_000
}

/** The SDK gives dates in this device's time zone. The year 1 is how the server writes "never". */
internal fun LocalDateTime.toEpochMs(): Long? =
    if (year < 1900) null else atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
