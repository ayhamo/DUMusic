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
