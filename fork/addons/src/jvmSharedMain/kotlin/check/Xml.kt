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
package org.simpmusic.fork.addons.check

import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/** A DASH manifest as elements. */
internal object Xml {
    private val LENGTH = Regex("P(?:([0-9.]+)D)?(?:T(?:([0-9.]+)H)?(?:([0-9.]+)M)?(?:([0-9.]+)S)?)?")

    fun parse(text: String): Element {
        // A manifest has no use for a doctype, and one can make the parser read files or eat the memory.
        if (text.contains("<!DOCTYPE", ignoreCase = true) || text.contains("<!ENTITY", ignoreCase = true)) throw ManifestRefused(ManifestRefused.UNREADABLE)
        val builder = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
        // The default one prints to the console.
        builder.setErrorHandler(DefaultHandler())
        return builder.parse(InputSource(StringReader(text))).documentElement
    }

    val Element.name: String get() = localName ?: tagName.substringAfter(':')

    fun Element.children(name: String? = null): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }.filter { name == null || it.name == name }

    /** `PT3M21.5S` and the like. */
    fun seconds(iso: String): Double? {
        val (days, hours, minutes, secs) = LENGTH.matchEntire(iso.trim())?.destructured ?: return null
        fun String.n() = toDoubleOrNull() ?: 0.0
        return (((days.n() * 24 + hours.n()) * 60 + minutes.n()) * 60 + secs.n()).takeIf { it > 0 }
    }
}
