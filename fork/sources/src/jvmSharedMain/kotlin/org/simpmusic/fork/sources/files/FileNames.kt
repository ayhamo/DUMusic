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
package org.simpmusic.fork.sources.files

import java.util.Locale

private val AUDIO = setOf(
    "aac", "aif", "aiff", "dff", "dsf", "flac", "m4a", "m4b", "mka", "mp3", "oga", "ogg", "opus", "wav", "weba", "webm", "wma",
)
private val PICTURES = setOf("jpg", "jpeg", "png", "webp")
private val COVER_NAMES = listOf("cover", "folder", "front", "albumart", "album", "artwork")

/** What systems and network drives keep beside the music. */
private val JUNK = setOf("\$recycle.bin", "system volume information", "@eadir", "#recycle", "lost+found")
private val TRACK_IN_FRONT = Regex("""^(\d{1,3})\s*[.\-]\s+(?=\S)""")
private val DISC_FOLDER = Regex("""(?i)^(?:cd|disc|disk)[ _-]*(\d{1,2})\b.*$""")

internal fun String.extension(): String = fileName().substringAfterLast('.', "").lowercase(Locale.ROOT)

internal fun String.withoutExtension(): String = if ('.' in fileName()) substringBeforeLast('.') else this

internal fun isAudioFile(path: String): Boolean = path.extension() in AUDIO

/** Hidden ones too: macOS leaves a `._song.mp3` beside every song it copies to a network drive. */
internal fun isJunk(path: String): Boolean = path.fileName().let { it.startsWith('.') || it.lowercase(Locale.ROOT) in JUNK }

/** The picture among [files] that is the album's: by its name, else simply the first. */
internal fun coverAmong(files: List<String>): String? {
    val pictures = files.filter { it.extension() in PICTURES }.sorted()
    return COVER_NAMES.firstNotNullOfOrNull { name ->
        pictures.find { it.fileName().withoutExtension().equals(name, ignoreCase = true) }
    } ?: pictures.firstOrNull()
}

/** 2 for a folder called `CD2` or `Disc 2 - Live`, which belongs to the album in the folder above. */
internal fun discOfFolder(folder: String): Int? = DISC_FOLDER.matchEntire(folder.fileName())?.groupValues?.get(1)?.toInt()

/** The folder of the whole album that the file [path] is in. */
internal fun albumFolder(path: String): String = path.folder().let { if (discOfFolder(it) != null) it.folder() else it }

/** What the name of a file without tags says: `03 - Artist - Title.mp3`. "99 Luftballons" keeps its 99. */
internal data class NameGuess(val title: String, val artist: String?, val track: Int?)

internal fun guessFromName(path: String): NameGuess {
    val name = path.fileName().withoutExtension().replace('_', ' ').trim()
    val track = TRACK_IN_FRONT.find(name)
    val rest = name.substring(track?.value?.length ?: 0)
    val artist = rest.substringBefore(" - ", "").trim().ifEmpty { null }
    val title = if (artist == null) rest else rest.substringAfter(" - ").trim()
    return NameGuess(title.ifEmpty { name }, artist, track?.groupValues?.get(1)?.toInt()?.takeIf { it > 0 })
}
