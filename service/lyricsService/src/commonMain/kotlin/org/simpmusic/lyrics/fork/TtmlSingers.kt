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
