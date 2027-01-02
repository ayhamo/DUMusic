/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.match


/** The word lists the matcher reads titles, credits and albums with. */
internal object MatchWords {
    /** Words that make a listing a different recording. On one side only, the row is refused. */
    val VERSION_WORDS = setOf(
        "remix", "remixes", "rmx", "refix", "flip", "bootleg", "mashup", "medley",
        "live", "concert", "unplugged", "acoustic", "instrumental", "karaoke",
        // A stem is not the song. "Vocals Only", "Acapella", "Backing Track"
        // and friends carry the right title and the right artist and are not
        // remotely the recording anybody asked for.
        "vocals", "vocal", "acapella", "acappella", "backing", "stems", "stem",
        "cover", "demo", "reprise", "remake", "rework", "extended", "edit",
        "version", "mix", "dub", "vip", "session", "sessions",
        "sped", "slowed", "reverb", "nightcore", "lofi", "orchestral", "symphonic",
        "part", "pt", "chapter",
        // Non-Latin spellings of the same takes. Without these a `カバー` or
        // `カラオケ` row carries no version marker and scores as the original.
        "カバー", "カラオケ", "リミックス", "ライブ", "アコースティック",
        "インスト", "バージョン", "歌ってみた", "踊ってみた", "弾いてみた",
        "翻唱", "现场", "現場", "混音", "不插电", "不插電",
        "커버", "라이브", "리믹스", "어쿠스틱",
        "кавер", "ремикс", "акустика", "лайв",
    )

    /** One take has one name in every language. */
    private val TAKES_BY_WORD: Map<String, String> = mapOf(
        "live" to listOf("ライブ", "现场", "現場", "라이브", "лайв"),
        "acoustic" to listOf("アコースティック", "어쿠스틱", "акустика"),
        "unplugged" to listOf("不插电", "不插電"),
        "cover" to listOf("カバー", "翻唱", "커버", "кавер"),
        "remix" to listOf("リミックス", "混音", "리믹스", "ремикс"),
        "karaoke" to listOf("カラオケ"),
        "instrumental" to listOf("インスト"),
        "version" to listOf("バージョン"),
    ).flatMap { (take, words) -> words.map { it to take } }.toMap()

    fun takes(versions: Set<String>): Set<String> = versions.mapTo(HashSet()) { TAKES_BY_WORD[it] ?: it }

    /** The [VERSION_WORDS] that mean a take even bare at the end of a title. The rest are real title words ("Let Me Live"). */
    val TRAILING_TAKES = setOf(
        "instrumental", "karaoke", "acapella", "acappella", "remix", "rmx", "nightcore",
    )

    /** Takes without the voice. An album that names one says it of every row on it. */
    val NOVOCAL_TAKES = setOf(
        "instrumental", "karaoke", "acapella", "acappella", "backing", "stems", "stem",
    )

    /** Asides that read like a version and describe the ordinary release. */
    val NEUTRAL_SEGMENTS = setOf(
        "albumversion", "originalversion", "originalmix", "singleversion",
        "radioversion", "radioedit", "stereoversion", "monoversion",
        "studioversion", "fullversion", "standardversion", "explicitversion", "cleanversion", "cleanedit",
        "deluxeversion", "originaltrack",
    )

    /** Where YouTube Music prints a type instead of an artist. */
    val YOUTUBE_TYPE_LABELS = setOf(
        "música", "musica", "vídeo", "video", "song", "album", "álbum", "artista", "artist",
    )

    /** Packaging words, worth nothing as a tie-break. */
    val NOISE_WORDS = setOf(
        "official", "video", "audio", "lyrics", "lyric", "lyrical", "visualizer",
        "song", "songs", "full", "music", "the", "and", "from", "feat", "ft",
        "featuring", "with", "new", "latest", "free", "download", "remaster",
        "remastered", "explicit", "clean", "bonus", "track", "deluxe", "original",
        "album", "single", "hd", "hq", "4k", "mp3",
    )

    /** Edition labels that don't make another release. */
    val ALBUM_NOISE_WORDS = setOf(
        "album", "deluxe", "edition", "expanded", "remaster", "remastered",
        "version", "explicit", "clean", "bonus", "anniversary",
    )

    /** Labels an upload hangs on the end of a title without brackets. */
    val TRAILING_NOISE = setOf(
        "song", "songs", "video", "audio", "lyrics", "lyric", "lyrical",
        "official", "full", "hd", "hq", "4k", "mp3", "ost", "soundtrack",
    )

    /** Dropped, so "Jack and Jill" and "Jack & Jill" are one title. */
    val JOINING_WORDS = setOf("and")

    fun takeOrNoise(word: String) = word in VERSION_WORDS || word in NOISE_WORDS
}
