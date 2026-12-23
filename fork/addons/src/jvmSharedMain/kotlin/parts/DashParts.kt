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
package org.simpmusic.fork.addons.parts

import org.simpmusic.fork.addons.check.ManifestLinks
import org.simpmusic.fork.addons.check.ManifestRefused
import org.simpmusic.fork.addons.check.Xml
import org.simpmusic.fork.addons.check.Xml.children
import org.simpmusic.fork.addons.check.Xml.name
import org.w3c.dom.Element
import kotlin.math.ceil

/** The parts of one Representation of a manifest that `DashRead` has already accepted. */
internal class DashParts(private val links: ManifestLinks) {
    fun list(at: String, text: String, representationId: String?): CopyParts {
        val root = Xml.parse(text)
        val period = root.children("Period").firstOrNull() ?: unreadable()
        val (set, rep) = period.children("AdaptationSet").flatMap { set -> set.children("Representation").map { set to it } }
            .firstOrNull { (_, rep) -> representationId == null || rep.getAttribute("id") == representationId } ?: unreadable()
        // The nearest level first, for the attributes; the addresses are nested from the outside.
        val levels = listOf(rep, set, period)
        val base = (listOf(root) + levels.reversed()).fold(at) { here, level ->
            level.children("BaseURL").firstOrNull()?.let { links.resolve(here, it.textContent.trim()) } ?: here
        }
        val seconds = Xml.seconds(period.getAttribute("duration")) ?: Xml.seconds(root.getAttribute("mediaPresentationDuration"))
        val templates = levels.flatMap { it.children("SegmentTemplate") }
        val lists = levels.flatMap { it.children("SegmentList") }
        return when {
            templates.isNotEmpty() -> template(templates, base, rep, seconds)
            lists.isNotEmpty() -> list(lists, base)
            else -> CopyParts(false, listOf(CopyParts.Part(base)))
        }
    }

    private fun template(levels: List<Element>, base: String, rep: Element, seconds: Double?): CopyParts {
        fun value(name: String) = levels.firstNotNullOfOrNull { it.getAttribute(name).ifBlank { null } }
        val media = value("media") ?: unreadable()
        val scale = value("timescale")?.toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
        val first = value("startNumber")?.toLongOrNull() ?: 1
        fun address(pattern: String, number: Long, time: Long) = links.resolve(base, fill(pattern, rep, number, time))

        val parts = ArrayList<CopyParts.Part>()
        val init = value("initialization")?.also { parts += CopyParts.Part(address(it, 0, 0)) }
        val timeline = levels.firstNotNullOfOrNull { it.children("SegmentTimeline").firstOrNull() }
        if (timeline != null) {
            val end = seconds?.let { (it * scale).toLong() + (value("presentationTimeOffset")?.toLongOrNull() ?: 0) }
            var time = 0L
            val rows = timeline.children("S")
            rows.forEachIndexed { i, row ->
                row.getAttribute("t").toLongOrNull()?.let { time = it }
                val length = row.getAttribute("d").toLongOrNull()?.takeIf { it > 0 } ?: unreadable()
                val repeats = row.getAttribute("r").toLongOrNull() ?: 0
                // A negative count means "until the next row, or the end".
                val until = rows.getOrNull(i + 1)?.getAttribute("t")?.toLongOrNull() ?: end ?: time
                val count = if (repeats >= 0) repeats + 1 else ceil((until - time) / length.toDouble()).toLong()
                for (k in 0 until count) {
                    if (parts.size > MOST) unreadable()
                    parts += CopyParts.Part(address(media, first + parts.size - (if (init != null) 1 else 0), time), seconds = length / scale)
                    time += length
                }
            }
        } else {
            val length = value("duration")?.toDoubleOrNull()?.takeIf { it > 0 }?.div(scale) ?: unreadable()
            val count = ceil((seconds ?: unreadable()) / length - 1e-6).toLong()
            if (count !in 1..MOST) unreadable()
            for (k in 0 until count) {
                val time = Math.round(k * length * scale)
                parts += CopyParts.Part(address(media, first + k, time), seconds = minOf(length, seconds - k * length))
            }
        }
        if (parts.none { it.seconds > 0 }) unreadable()
        return CopyParts(init != null, parts)
    }

    private fun list(levels: List<Element>, base: String): CopyParts {
        val init = levels.firstNotNullOfOrNull { it.children("Initialization").firstOrNull() }
        val owner = levels.firstOrNull { it.children("SegmentURL").isNotEmpty() } ?: unreadable()
        fun value(name: String) = levels.firstNotNullOfOrNull { it.getAttribute(name).toDoubleOrNull() }
        val seconds = (value("duration") ?: 1.0) / (value("timescale") ?: 1.0)
        val parts = owner.children("SegmentURL").map { part(base, it.getAttribute("media"), it.getAttribute("mediaRange"), seconds) }
        val first = init?.let { part(base, it.getAttribute("sourceURL"), it.getAttribute("range"), 0.0) }
        return CopyParts(first != null, listOfNotNull(first) + parts)
    }

    /** @param range `first-last`, both included. */
    private fun part(base: String, name: String, range: String, seconds: Double): CopyParts.Part {
        val url = if (name.isBlank()) base else links.resolve(base, name)
        if (range.isBlank()) return CopyParts.Part(url, seconds = seconds)
        val from = range.substringBefore('-').trim().toLongOrNull() ?: unreadable()
        val to = range.substringAfter('-').trim().toLongOrNull() ?: unreadable()
        return CopyParts.Part(url, from, to - from + 1, seconds)
    }

    private fun fill(pattern: String, rep: Element, number: Long, time: Long): String = NAME.replace(pattern) { match ->
        val width = match.groupValues[2].toIntOrNull() ?: 1
        when (match.groupValues[1]) {
            "RepresentationID" -> rep.getAttribute("id")
            "Bandwidth" -> rep.getAttribute("bandwidth").padStart(width, '0')
            "Number" -> number.toString().padStart(width, '0')
            "Time" -> time.toString().padStart(width, '0')
            else -> "$"
        }
    }

    private fun unreadable(): Nothing = throw ManifestRefused(ManifestRefused.UNREADABLE)

    private companion object {
        /** More pieces than any song has. */
        const val MOST = 20_000
        val NAME = Regex("\\$(?:(RepresentationID|Number|Time|Bandwidth)(?:%0(\\d+)d)?)?\\$")
    }
}
