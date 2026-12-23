package org.simpmusic.fork.addons.check

import org.simpmusic.fork.addons.check.ManifestRefused.Companion.DOLBY_ONLY
import org.simpmusic.fork.addons.check.ManifestRefused.Companion.ENCRYPTED
import org.simpmusic.fork.addons.check.ManifestRefused.Companion.LIVE
import org.simpmusic.fork.addons.check.ManifestRefused.Companion.NOT_ATMOS
import org.simpmusic.fork.addons.check.ManifestRefused.Companion.PERIODS
import org.simpmusic.fork.addons.check.ManifestRefused.Companion.UNREADABLE
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

/** DASH manifests by the rulebook (§8.1.5). */
internal class DashRead(private val links: ManifestLinks, private val atmos: Boolean) {
    private class Audio(val set: Element, val rep: Element) {
        /** A value of the Representation, or the one its AdaptationSet gives for all. */
        fun value(name: String) = rep.getAttribute(name).ifBlank { set.getAttribute(name) }

        val codecs = ManifestCodecs.split(value("codecs"))
        val bandwidth = value("bandwidth").toLongOrNull() ?: 0
    }

    fun read(url: String, text: String): ManifestPick {
        val root = parse(text)
        if (root.name != "MPD") throw ManifestRefused(UNREADABLE)
        if (root.getAttribute("type").equals("dynamic", ignoreCase = true)) throw ManifestRefused(LIVE)
        if (root.getElementsByTagNameNS("*", "ContentProtection").length > 0) throw ManifestRefused(ENCRYPTED)
        val periods = root.children("Period")
        if (periods.size > 1) throw ManifestRefused(PERIODS)
        val period = periods.firstOrNull() ?: throw ManifestRefused(UNREADABLE)

        val audio = period.children("AdaptationSet").filter(::isAudio).flatMap { set -> set.children("Representation").map { Audio(set, it) } }
        if (audio.isEmpty()) throw ManifestRefused(UNREADABLE)
        val best = audio.filter { ManifestCodecs.fits(it.codecs, atmos) }.maxByOrNull { it.bandwidth }
            ?: throw ManifestRefused(if (atmos) NOT_ATMOS else DOLBY_ONLY)
        checkLinks(root, url)
        val seconds = seconds(period.getAttribute("duration")) ?: seconds(root.getAttribute("mediaPresentationDuration"))
        checkTemplate(listOf(best.rep, best.set, period), seconds)

        return ManifestPick(
            url = url,
            representationId = best.rep.getAttribute("id").ifBlank { null },
            durationSec = seconds,
            codec = ManifestCodecs.plain(best.codecs.firstOrNull()),
            kbps = (best.bandwidth / 1000).toInt().takeIf { it > 0 },
            sampleRate = best.value("audioSamplingRate").split(' ').last().toIntOrNull(),
        )
    }

    private fun isAudio(set: Element): Boolean {
        fun Element.saysAudio() = getAttribute("contentType") == "audio" || getAttribute("mimeType").startsWith("audio")
        return set.saysAudio() || set.children("Representation").any { it.saysAudio() } || set.children("ContentComponent").any { it.saysAudio() }
    }

    /** Every address in the manifest, each against the BaseURL in force where it stands. */
    private fun checkLinks(element: Element, base: String) {
        val here = element.children("BaseURL").firstOrNull()?.let { links.resolve(base, it.textContent.trim()) } ?: base
        val names = when (element.name) {
            "SegmentTemplate" -> listOf("media", "initialization", "index")
            "Initialization", "RepresentationIndex" -> listOf("sourceURL")
            "SegmentURL" -> listOf("media", "index")
            else -> emptyList()
        }
        names.map(element::getAttribute).filter { it.isNotBlank() }.forEach { links.resolve(here, it) }
        listOf("range", "mediaRange", "indexRange").map(element::getAttribute).filter { it.isNotBlank() }.forEach(::checkRange)
        element.children().filter { it.name != "BaseURL" }.forEach { checkLinks(it, here) }
    }

    private fun checkRange(range: String) {
        val from = range.substringBefore('-').trim().toLongOrNull()
        val to = range.substringAfter('-', "").trim().toLongOrNull()
        if (from == null || to == null || to < from) throw ManifestRefused(UNREADABLE)
    }

    /** A template that makes no segment. Its attributes come from the nearest level that has them. */
    private fun checkTemplate(levels: List<Element>, seconds: Double?) {
        val templates = levels.flatMap { it.children("SegmentTemplate") }
        if (templates.isEmpty()) return
        val timeline = templates.firstNotNullOfOrNull { it.children("SegmentTimeline").firstOrNull() }
        val length = templates.firstNotNullOfOrNull { it.getAttribute("duration").toDoubleOrNull() } ?: 0.0
        val some = if (timeline != null) timeline.children("S").isNotEmpty() else length > 0 && seconds != null
        if (!some || templates.none { it.getAttribute("media").isNotBlank() }) throw ManifestRefused(UNREADABLE)
    }

    private fun seconds(iso: String): Double? {
        val (days, hours, minutes, secs) = LENGTH.matchEntire(iso.trim())?.destructured ?: return null
        fun String.n() = toDoubleOrNull() ?: 0.0
        return (((days.n() * 24 + hours.n()) * 60 + minutes.n()) * 60 + secs.n()).takeIf { it > 0 }
    }

    private fun parse(text: String): Element {
        // A manifest has no use for a doctype, and one can make the parser read files or eat the memory.
        if (text.contains("<!DOCTYPE", ignoreCase = true) || text.contains("<!ENTITY", ignoreCase = true)) throw ManifestRefused(UNREADABLE)
        val builder = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
        // The default one prints to the console.
        builder.setErrorHandler(DefaultHandler())
        return builder.parse(InputSource(StringReader(text))).documentElement
    }

    private val Element.name: String get() = localName ?: tagName.substringAfter(':')

    private fun Element.children(name: String? = null): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }.filter { name == null || it.name == name }

    private companion object {
        val LENGTH = Regex("P(?:([0-9.]+)D)?(?:T(?:([0-9.]+)H)?(?:([0-9.]+)M)?(?:([0-9.]+)S)?)?")
    }
}
