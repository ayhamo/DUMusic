/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.net

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Which links may be opened, and how one may be shown (rulebook §1). */
object Links {
    const val NOT_HTTPS = "not https"
    const val THIS_MACHINE = "points at this machine"

    private val LOCAL_TEST_HOSTS = setOf("localhost", "127.0.0.1")
    private val IN_TEXT = Regex("""[a-z][a-z0-9+.-]*://[^\s'"<>)]+""", RegexOption.IGNORE_CASE)

    /** Set by this module's own PC tests alone, for a mock addon on this computer. Nothing outside the module can. */
    @Volatile
    internal var localTestServer = false

    /**
     * Why [link] may not be opened, or null. Asked of an addon's own address, of every link it gives and
     * of every redirect: `https` only, and never to this machine, where it could aim the app at a
     * service of the user's.
     */
    fun refusal(link: String): String? {
        val url = link.trim().toHttpUrlOrNull()
            ?: return if (link.trim().startsWith("https:", ignoreCase = true)) "not a usable link" else NOT_HTTPS
        return when {
            localTestServer && url.host in LOCAL_TEST_HOSTS -> null
            !url.isHttps -> NOT_HTTPS
            ThisMachine.holds(url.host) -> THIS_MACHINE
            else -> null
        }
    }

    /** The host alone, the only part of a link that may be shown: the rest can hold the user's key. */
    fun shownHost(link: String): String = link.trim().toHttpUrlOrNull()?.host ?: "a link with no host"

    /** [text] with every link in it cut to its host. */
    fun scrub(text: String): String = IN_TEXT.replace(text) { shownHost(it.value) }
}
