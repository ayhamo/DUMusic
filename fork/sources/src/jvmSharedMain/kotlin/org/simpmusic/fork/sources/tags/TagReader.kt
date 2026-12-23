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
package org.simpmusic.fork.sources.tags

import org.simpmusic.fork.sources.media.BlockReader
import org.simpmusic.fork.sources.media.RangeReader

/**
 * Reads tags, length, cover and lyrics from FLAC, Ogg (Vorbis, Opus), MP3, AAC, MP4, WAV, AIFF and
 * WebM/Matroska files. Only the parts that hold them are read, never the audio, so it also works over
 * a network. The format is told by the content, not by the file's name.
 */
internal object TagReader {
    /** Empty for a format without tags or with broken ones. Throws only when [reader] does. */
    fun read(reader: RangeReader): TagCollector {
        val file = Window(BlockReader(reader))
        val found = TagCollector()
        try {
            val head = String(file.bytesUpTo(0, 12), Charsets.ISO_8859_1).padEnd(12)
            when {
                head.startsWith("fLaC") -> readFlac(file, found)
                head.startsWith("OggS") -> readOgg(file, found)
                head.startsWith("RIFF") -> readWav(file, found)
                head.startsWith("FORM") -> readAiff(file, found)
                head.startsWith("\u001AE\u00DF\u00A3") -> readMatroska(file, found)
                head.substring(4, 8) == "ftyp" -> readMp4(file, found)
                else -> readMpeg(file, found)
            }
        } catch (_: BadTag) {
            // What was found before the damage still counts.
        }
        return found
    }
}
