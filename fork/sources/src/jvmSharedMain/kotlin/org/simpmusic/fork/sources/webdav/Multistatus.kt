/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.webdav

import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.ParserConfigurationException
import javax.xml.parsers.SAXParserFactory

/** One file or folder of a WebDAV listing, as the server wrote it. */
internal data class DavEntry(
    val href: String,
    val isFolder: Boolean,
    val size: Long?,
    val modified: String?,
    val etag: String?,
)

/**
 * Reads the answer to a PROPFIND.
 *
 * XML can make its reader fetch files and addresses (XXE) or grow without end ("billion laughs"), both
 * through a DOCTYPE. A listing never needs one, so a document that has it is refused before any parser
 * sees it. That also works on Android, whose parser doesn't know the usual switches. [xml] is text
 * already, so no other encoding can hide it.
 */
internal fun parseMultistatus(xml: String): List<DavEntry> {
    if (xml.contains("<!DOCTYPE", ignoreCase = true) || xml.contains("<!ENTITY", ignoreCase = true)) throw notWebDav()
    val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
    for (feature in listOf(XMLConstants.FEATURE_SECURE_PROCESSING, "http://apache.org/xml/features/disallow-doctype-decl")) {
        try {
            factory.setFeature(feature, true)
        } catch (_: ParserConfigurationException) {
            // Not a switch this parser has.
        } catch (_: SAXException) {
            // The same.
        }
    }
    val handler = MultistatusHandler()
    try {
        factory.newSAXParser().parse(InputSource(StringReader(xml.removePrefix("\uFEFF"))), handler)
    } catch (_: SAXException) {
        throw notWebDav()
    }
    if (!handler.isMultistatus) throw notWebDav()
    return handler.entries
}

internal fun notWebDav() = SourceException(Problem.Server, "Something answered at that address, but not a WebDAV folder")

private class MultistatusHandler : DefaultHandler() {
    val entries = mutableListOf<DavEntry>()
    var isMultistatus = false
    private val open = ArrayDeque<String>()
    private val text = StringBuilder()
    private val values = HashMap<String, String>()

    override fun startElement(uri: String?, localName: String, qName: String?, attributes: Attributes?) {
        if (open.isEmpty()) isMultistatus = localName == "multistatus"
        if (localName == "response") values.clear()
        if (localName == "collection" && open.lastOrNull() == "resourcetype") values["collection"] = "yes"
        open.addLast(localName)
        text.clear()
    }

    override fun characters(characters: CharArray, start: Int, length: Int) {
        text.append(characters, start, length)
    }

    override fun endElement(uri: String?, localName: String, qName: String?) {
        open.removeLast()
        val value = text.toString().trim()
        text.clear()
        when (localName) {
            // Properties the server doesn't have come as empty ones in a second group.
            "href" -> if (open.lastOrNull() == "response") values.putIfAbsent(localName, value)
            "getcontentlength", "getlastmodified", "getetag" -> if (value.isNotEmpty()) values.putIfAbsent(localName, value)
            "response" -> entry()?.let(entries::add)
        }
    }

    private fun entry(): DavEntry? = values["href"]?.let {
        DavEntry(it, "collection" in values, values["getcontentlength"]?.toLongOrNull(), values["getlastmodified"], values["getetag"])
    }
}
