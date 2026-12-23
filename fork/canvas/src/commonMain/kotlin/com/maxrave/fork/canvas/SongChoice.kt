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
package com.maxrave.fork.canvas

/** What the listener chose for one song's canvas. The default means: as in settings. */
data class SongChoice(
    /** Sources switched off for this song. */
    val off: Set<CanvasSource> = emptySet(),
    /** Another video, picked by hand. */
    val video: String? = null,
    /** Another part, in milliseconds of [partVideo]. */
    val partMs: Long? = null,
    val partVideo: String? = null,
    /** Videos turned away for good. */
    val rejected: Set<String> = emptySet(),
    /** The source to ask first. */
    val use: CanvasSource? = null,
) {
    val isDefault: Boolean get() = this == SongChoice()

    /** The settings' [order] as this song has it. A picked video makes the music video come first. */
    fun order(order: List<CanvasSource>): List<CanvasSource> {
        val on = order.filter { it !in off }
        val first = use ?: CanvasSource.MUSIC_VIDEO.takeIf { video != null }
        return if (first != null && first in on) listOf(first) + (on - first) else on
    }

    fun switched(
        source: CanvasSource,
        on: Boolean,
    ): SongChoice = if (on) copy(off = off - source) else copy(off = off + source, use = use.takeIf { it != source })

    fun withVideo(id: String): SongChoice =
        copy(
            video = id,
            partMs = null,
            partVideo = null,
            rejected = rejected - id,
            off = off - CanvasSource.MUSIC_VIDEO,
            use = CanvasSource.MUSIC_VIDEO,
        )

    fun withPart(
        id: String,
        startMs: Long,
    ): SongChoice = copy(partMs = startMs, partVideo = id)

    /** Never [id] again for this song; a pick or a part of it goes too. */
    fun without(id: String): SongChoice =
        copy(
            rejected = rejected + id,
            video = video.takeIf { it != id },
            partMs = partMs.takeIf { partVideo != id },
            partVideo = partVideo.takeIf { it != id },
            use = use.takeIf { video != id },
        )

    /** Names the loop this choice leads to, so each choice keeps its own file. Empty without a choice of video. */
    val loopKey: String
        get() =
            if (video == null && partMs == null && rejected.isEmpty()) {
                ""
            } else {
                listOf(video.orEmpty(), partVideo.orEmpty(), partMs?.toString().orEmpty(), rejected.sorted().joinToString(",")).joinToString("|")
            }

    fun line(): String =
        listOf(
            off.joinToString(",") { it.id },
            video.orEmpty(),
            partMs?.toString().orEmpty(),
            partVideo.orEmpty(),
            rejected.joinToString(","),
            use?.id.orEmpty(),
        ).joinToString("|")

    companion object {
        /** Anything unreadable falls back to the default. */
        fun parse(line: String?): SongChoice {
            val parts = line.orEmpty().split('|')
            fun text(index: Int) = parts.getOrNull(index)?.takeIf { it.isNotBlank() }
            fun list(index: Int) = text(index).orEmpty().split(',').filter { it.isNotBlank() }
            val partVideo = text(3)
            val partMs = text(2)?.toLongOrNull()?.takeIf { it >= 0 && partVideo != null }
            return SongChoice(
                off = list(0).mapNotNull(CanvasSource::of).toSet(),
                video = text(1),
                partMs = partMs,
                partVideo = partVideo.takeIf { partMs != null },
                rejected = list(4).toSet(),
                use = CanvasSource.of(text(5)),
            )
        }
    }
}

/** Which music-video rows a song's menu has. */
data class VideoRows(
    val videoSwitch: Boolean,
    val pickVideo: Boolean,
    val pickPart: Boolean,
    val notThisVideo: Boolean,
)

/** [videosOn]: the source is on in settings. [showing]: the loop is what the song shows now. */
fun videoRows(
    videosOn: Boolean,
    isSong: Boolean,
    hasLoop: Boolean,
    off: Boolean,
    showing: Boolean,
): VideoRows {
    val possible = videosOn && isSong
    val shows = possible && showing && !off
    return VideoRows(videoSwitch = possible && (hasLoop || off), pickVideo = possible && !off, pickPart = shows, notThisVideo = shows)
}

/** The loop's start and the other parts once [pickMs] is picked: the old part takes the picked one's place. */
fun pickPart(
    startMs: Long,
    others: List<Long>,
    pickMs: Long,
): Pair<Long, List<Long>> {
    if (pickMs == startMs) return startMs to others
    val moved = if (pickMs in others) others.map { if (it == pickMs) startMs else it } else listOf(startMs) + others
    return pickMs to moved.filter { it != pickMs }.distinct()
}

/** What "Pick another video" offers: the search's order, at most ten, without the ones turned away. */
fun <V> videoChoices(
    found: List<V>,
    rejected: Set<String>,
    pairing: String? = null,
    id: (V) -> String,
): List<V> =
    found
        .sortedBy { id(it) != pairing }
        .distinctBy(id)
        .take(10)
        .filter { id(it) !in rejected }
