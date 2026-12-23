/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.match

import org.simpmusic.fork.addons.Song

/** YouTube's channel names in place of an artist: "The Weeknd - Topic", "TheWeekndVEVO". */
internal object ChannelName {
    private val TOPIC = Regex(" - Topic$")
    private val VEVO = Regex("^(\\S{2,}?)VEVO$", RegexOption.IGNORE_CASE)
    private val HEAD = Regex("^(.+?)\\s+[-–—]\\s+\\S")
    private val WORD_START = Regex("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])")

    /** [song] credited to the artist its channel belongs to. */
    fun tidy(song: Song): Song = song.copy(artist = song.artist.split(", ").joinToString(", ") { artistOf(it, song.title) })

    private fun artistOf(channel: String, title: String): String {
        val name = channel.trim().replace(TOPIC, "")
        val run = VEVO.find(name)?.groupValues?.get(1) ?: return name
        // The title often spells it out ("AC/DC - Thunderstruck"); if not, the capitals tell the words apart.
        val spelled = HEAD.find(title)?.groupValues?.get(1)?.takeIf { letters(it) == letters(run) }
        return spelled ?: run.replace(WORD_START, " ")
    }

    private fun letters(text: String) = text.lowercase().filter { it.isLetterOrDigit() }
}
