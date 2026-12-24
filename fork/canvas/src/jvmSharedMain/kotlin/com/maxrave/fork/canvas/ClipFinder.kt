package com.maxrave.fork.canvas

/** One video through the gate. */
internal sealed interface Gated<out T> {
    data class Pass<T>(
        val value: T,
    ) : Gated<T>

    data class Refused(
        val why: VideoGate.Refusal,
    ) : Gated<Nothing>
}

/** What the search came to: a loop from [videoId], or [why] there is none. */
internal data class Found<T>(
    val value: T?,
    val videoId: String?,
    val why: VideoGate.Refusal?,
    val otherSearches: Int = 0,
)

/**
 * The order videos are tried in, on any network, so tests can run it on a made-up one:
 *  1. the video the listener picked, as it is;
 *  2. the search's first match, if it is the official video and its title says nothing else;
 *  3. refused for its type or title: one more search, up to two of its videos;
 *  4. none better: the first match after all, unless it can't make a loop;
 *  5. no match at all: a lyric video by the artist.
 *
 * [gate] gets `own = true` where a video's type and title no longer count. Follows Prism's ClipFinder (GPL-3.0), changed for MusicFork, 2026.
 */
internal fun <T> findClip(
    songTitle: String,
    isSong: Boolean,
    picked: VideoHit?,
    onlyPicked: Boolean,
    first: () -> VideoHit?,
    others: () -> List<VideoHit>,
    lyricVideo: () -> VideoHit?,
    gate: (video: VideoHit, own: Boolean) -> Gated<T>,
): Found<T> {
    fun none(
        why: VideoGate.Refusal,
        searches: Int = 0,
    ) = Found<T>(null, null, why, searches)

    fun asItIs(
        video: VideoHit,
        searches: Int = 0,
    ) = when (val result = gate(video, true)) {
        is Gated.Pass -> Found(result.value, video.id, null, searches)
        is Gated.Refused -> none(result.why, searches)
    }

    if (!isSong) return none(VideoGate.Refusal.NOT_A_SONG)
    if (picked != null) {
        val found = asItIs(picked)
        if (found.value != null || onlyPicked) return found
    } else if (onlyPicked) {
        return none(VideoGate.Refusal.NO_VIDEO)
    }
    val match = first() ?: return lyricVideo()?.let { asItIs(it) } ?: none(VideoGate.Refusal.NO_VIDEO)
    when (val result = gate(match, false)) {
        is Gated.Pass -> return Found(result.value, match.id, null)
        is Gated.Refused -> if (result.why !in VideoGate.SEARCH_AGAIN) return none(result.why)
    }
    others()
        .filter { it.id != match.id && !VideoGate.titleSays(songTitle, it.title) }
        .distinctBy { it.id }
        .take(2)
        .forEach { other ->
            val result = gate(other, false)
            if (result is Gated.Pass) return Found(result.value, other.id, null, 1)
        }
    return asItIs(match, searches = 1)
}
