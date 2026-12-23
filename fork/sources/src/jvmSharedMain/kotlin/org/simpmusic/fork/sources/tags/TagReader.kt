/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
