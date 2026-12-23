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
package org.simpmusic.fork.sources.webdav

import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.assertProblem
import org.simpmusic.fork.sources.inTemporaryFolder
import org.simpmusic.fork.sources.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class MultistatusTest {
    @Test
    fun `an ordinary listing, whatever its prefixes`() {
        val entries = parseMultistatus(
            """<?xml version="1.0"?><D:multistatus xmlns:D="DAV:" xmlns:o="urn:x">
              <D:response><D:href>/dav/A%20b/</D:href><D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat></D:response>
              <D:response><D:href>/dav/c&amp;d.mp3</D:href>
                <D:propstat><D:prop><D:resourcetype/><D:getcontentlength>12</D:getcontentlength><D:getetag>"x"</D:getetag>
                  <o:owner><D:href>/someone</D:href></o:owner></D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat>
                <D:propstat><D:prop><D:getlastmodified/></D:prop><D:status>HTTP/1.1 404 Not Found</D:status></D:propstat>
              </D:response></D:multistatus>""",
        )
        assertEquals(listOf(DavEntry("/dav/A%20b/", true, null, null, null), DavEntry("/dav/c&d.mp3", false, 12, null, "\"x\"")), entries)
        assertEquals(1, parseMultistatus("""<multistatus xmlns="DAV:"><response><href>/a</href></response></multistatus>""").size)
    }

    @Test
    fun `an entity that names a file is refused and not read`() = inTemporaryFolder { folder ->
        val secret = folder.put("secret.txt", "TOP-SECRET".encodeToByteArray())
        val xml = """<?xml version="1.0"?><!DOCTYPE d [<!ENTITY x SYSTEM "${secret.toURI()}">]>
            <multistatus xmlns="DAV:"><response><href>/&x;</href></response></multistatus>"""
        val failure = assertProblem(Problem.Server) { parseMultistatus(xml) }
        assertFalse(failure.toString().contains("SECRET"))
    }

    @Test
    fun `a document that grows without end is refused`() {
        val more = (1..9).joinToString("") { """<!ENTITY l$it "${"&l${it - 1};".repeat(10)}">""" }
        val xml = """<!DOCTYPE d [<!ENTITY l0 "ha">$more]><multistatus xmlns="DAV:"><response><href>&l9;</href></response></multistatus>"""
        assertProblem(Problem.Server) { parseMultistatus(xml) }
    }

    @Test
    fun `a web page isn't a folder`() {
        for (text in listOf("<html><body>Hi</body></html>", "<html><p>Hi", "", "{}")) assertProblem(Problem.Server) { parseMultistatus(text) }
    }
}
