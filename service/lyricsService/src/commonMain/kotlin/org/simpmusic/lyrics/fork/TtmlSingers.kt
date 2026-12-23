/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

/** The singer of each `<p>` of a TTML file: its own `ttm:agent`, or else its `<div>`'s or the `<body>`'s. */
internal class TtmlSingers(
    private val ttml: String,
) {
    private val types: Map<String, SingerType> =
        AGENT
            .findAll(ttml)
            .mapNotNull { agent ->
                val id = agent.value.attribute("xml:id") ?: return@mapNotNull null
                val type =
                    when (agent.value.attribute("type")) {
                        null -> return@mapNotNull null
                        "group" -> SingerType.GROUP
                        "other" -> SingerType.OTHER
                        else -> SingerType.PERSON
                    }
                id to type
            }.toMap()

    /** [start] is where the `<p` begins in the file. */
    fun at(start: Int): Singer? {
        val id = tagAt(start) ?: enclosing("div", start) ?: enclosing("body", start) ?: return null
        return Singer(id, types[id] ?: Singer.typeOf(id))
    }

    private fun tagAt(start: Int): String? = ttml.substring(start, ttml.indexOf('>', start).coerceAtLeast(start)).attribute("ttm:agent")

    private fun enclosing(
        tag: String,
        position: Int,
    ): String? {
        val open = ttml.lastIndexOf("<$tag", position)
        return if (open < 0 || ttml.lastIndexOf("</$tag", position) > open) null else tagAt(open)
    }

    private fun String.attribute(name: String): String? = Regex("""\s$name="([^"]+)"""").find(this)?.groupValues?.get(1)

    private companion object {
        val AGENT = Regex("""<ttm:agent\s[^>]*>""")
    }
}
