package com.maxrave.fork.canvas

import java.util.Locale

/**
 * What a video has to pass before it is cut: YouTube Music calls it the official video, its title doesn't say it is
 * something else (a lyric video, a live take, a fancam), and it plays. Follows Prism's ClipGate (GPL-3.0), changed for MusicFork, 2026.
 */
internal object VideoGate {
    private const val OMV = "MUSIC_VIDEO_TYPE_OMV"

    /** YouTube Music calls the video the official music video. */
    fun official(type: String?): Boolean = type == OMV || type == "OMV"

    /** An OK answer, not private, not live now (or live with no length yet). */
    fun playable(status: String?, isPrivate: Boolean, isLive: Boolean, isLiveContent: Boolean, lengthSec: Long): Boolean =
        status == "OK" && !isPrivate && !isLive && !(isLiveContent && lengthSec <= 0)

    /** A word only where it stands alone ("live" is not in "alive", "stage" not in "backstage"). */
    private fun words(vararg w: String) = w.map { Regex("(?<![\\p{L}\\p{N}])${Regex.escape(it)}(?![\\p{L}\\p{N}])") }

    private val WORDS = words(
        "audio", "karaoke", "chords", "performance", "live", "stage", "cover", "fancam", "fan cam",
        "recording", "jukebox", "bgm",
        // Spanish, Portuguese.
        "en vivo", "ao vivo", "en directo",
    )

    /** "Lyric video" and its like: let through for a song with no other video ([titleSays] `lyricsOk`). */
    private val LYRIC_WORDS = words("lyric", "lyrics", "lyrical", "letra", "letras", "paroles", "testo")
    private val LYRIC_SCRIPT = setOf("가사", "歌詞", "歌词")
    private val FULL_SONG = words("full song").single()
    private val VIDEO = words("video").single()

    /** Words in scripts without spaces between words: matched anywhere in the title. */
    private val SCRIPT = listOf(
        "직캠", "무대", "가사", "라이브", // Korean: fancam, stage, lyrics, live
        "推しカメラ", "歌詞", "ライブ", "歌ってみた", // Japanese: member cam, lyrics, live, "I sang it" covers
        "歌词", "现场", "翻唱", // Chinese: lyrics, live, cover
    )

    /**
     * Whether a video's title says it is not the music video itself. A word in the song's own title
     * doesn't count (a live album's song may use its live video). "Full song" counts only when the
     * title doesn't also say video ("Full Video Song" is the video). [lyricsOk]: a lyric video passes.
     */
    fun titleSays(songTitle: String, videoTitle: String, lyricsOk: Boolean = false): Boolean {
        val song = songTitle.lowercase(Locale.ROOT)
        val video = videoTitle.lowercase(Locale.ROOT)
        fun counts(r: Regex) = r.containsMatchIn(video) && !r.containsMatchIn(song)
        if (WORDS.any(::counts)) return true
        if (!lyricsOk && LYRIC_WORDS.any(::counts)) return true
        if (FULL_SONG.containsMatchIn(video) && !VIDEO.containsMatchIn(video) && !FULL_SONG.containsMatchIn(song)) return true
        return (if (lyricsOk) SCRIPT - LYRIC_SCRIPT else SCRIPT).any { it in video && it !in song }
    }

    /**
     * Why a song has no loop. [RESTRICTED]: YouTube won't play the video.
     */
    enum class Refusal { NOT_A_SONG, NO_VIDEO, NOT_OFFICIAL, TITLE, RESTRICTED, NO_STREAM, STILL, FLASHING }

    /** A first video refused for these is not the last word: another is tried. */
    val SEARCH_AGAIN = setOf(Refusal.NOT_OFFICIAL, Refusal.TITLE)
}
