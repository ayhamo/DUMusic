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

import org.simpmusic.fork.addons.check.HlsText.attributes
import org.simpmusic.fork.addons.check.HlsText.lines
import org.simpmusic.fork.addons.check.ManifestRefused.Companion.DOLBY_ONLY
import org.simpmusic.fork.addons.check.ManifestRefused.Companion.ENCRYPTED
import org.simpmusic.fork.addons.check.ManifestRefused.Companion.INITS
import org.simpmusic.fork.addons.check.ManifestRefused.Companion.LIVE
import org.simpmusic.fork.addons.check.ManifestRefused.Companion.NOT_ATMOS
import org.simpmusic.fork.addons.check.ManifestRefused.Companion.UNREADABLE

/** HLS playlists by the rulebook (§8.1.5). */
internal class HlsRead(private val links: ManifestLinks, private val atmos: Boolean) {
    private class Variant(val url: String, val bandwidth: Long, val codecs: List<String>, val audioGroup: String?)

    private class Rendition(val url: String, val group: String, val isDefault: Boolean)

    /** @param fetch a playlist's final address and its text. */
    suspend fun read(url: String, text: String, fetch: suspend (String) -> Pair<String, String>): ManifestPick {
        val lines = lines(text)
        if (!isMaster(lines)) return media(url, lines, null, null)
        if (isEncrypted(lines)) throw ManifestRefused(ENCRYPTED)

        val variants = variants(url, lines)
        val renditions = renditions(url, lines)
        val usable = variants.filter { ManifestCodecs.fits(ManifestCodecs.audio(it.codecs), atmos) }
        if (usable.isEmpty()) throw ManifestRefused(if (variants.isEmpty()) UNREADABLE else if (atmos) NOT_ATMOS else DOLBY_ONLY)
        // Audio-only first, then the most bits.
        val best = usable.sortedWith(
            compareByDescending<Variant> { v -> v.codecs.isNotEmpty() && v.codecs.none(ManifestCodecs::isVideo) }.thenByDescending { it.bandwidth },
        ).first()
        val group = renditions.filter { it.group == best.audioGroup }
        val chosen = (group.firstOrNull { it.isDefault } ?: group.firstOrNull())?.url ?: best.url

        val (at, mediaText) = fetch(chosen)
        val mediaLines = lines(mediaText)
        if (mediaLines.firstOrNull { it.isNotEmpty() } != "#EXTM3U" || isMaster(mediaLines)) throw ManifestRefused(UNREADABLE)
        val codec = ManifestCodecs.audio(best.codecs).firstOrNull { CopyVerdict.isDolby(it) == atmos }
        val audioOnly = best.codecs.isNotEmpty() && best.codecs.none(ManifestCodecs::isVideo)
        return media(at, mediaLines, codec, (best.bandwidth / 1000).toInt().takeIf { audioOnly && it > 0 })
    }

    private fun variants(url: String, lines: List<String>): List<Variant> = lines.mapIndexedNotNull { i, line ->
        if (!line.startsWith("#EXT-X-STREAM-INF")) return@mapIndexedNotNull null
        val ref = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return@mapIndexedNotNull null
        val a = attributes(line)
        Variant(links.resolve(url, ref), a["BANDWIDTH"]?.toLongOrNull() ?: 0, ManifestCodecs.split(a["CODECS"]), a["AUDIO"])
    }

    /** Those with a link of their own; without one the audio is inside the variant. */
    private fun renditions(url: String, lines: List<String>): List<Rendition> =
        lines.filter { it.startsWith("#EXT-X-MEDIA:") }.map(::attributes).filter { it["TYPE"] == "AUDIO" }.mapNotNull { a ->
            a["URI"]?.let { Rendition(links.resolve(url, it), a["GROUP-ID"].orEmpty(), a["DEFAULT"] == "YES") }
        }

    private fun media(url: String, lines: List<String>, codec: String?, kbps: Int?): ManifestPick {
        if (isEncrypted(lines)) throw ManifestRefused(ENCRYPTED)
        if (lines.none { it.startsWith("#EXT-X-ENDLIST") }) throw ManifestRefused(LIVE)
        val maps = lines.filter { it.startsWith("#EXT-X-MAP") }.map(::attributes).distinct()
        if (maps.size > 1) throw ManifestRefused(INITS)
        if (maps.any { it["URI"].isNullOrBlank() }) throw ManifestRefused(UNREADABLE)
        val segments = lines.filter { it.isNotEmpty() && !it.startsWith("#") }.map { links.resolve(url, it) }
        if (segments.isEmpty()) throw ManifestRefused(UNREADABLE)

        val ranges = lines.filter { it.startsWith("#EXT-X-BYTERANGE:") }.map { span(segments.first(), it.substringAfter(':')) }
        val init = maps.firstOrNull()?.let { map ->
            val link = links.resolve(url, map.getValue("URI"))
            map["BYTERANGE"]?.let { span(link, it) } ?: ByteSpan(link)
        }
        return ManifestPick(
            url = url,
            durationSec = lines.filter { it.startsWith("#EXTINF:") }
                .sumOf { it.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0 }.takeIf { it > 0 },
            codec = ManifestCodecs.plain(codec),
            kbps = kbps,
            head = init ?: ranges.firstOrNull() ?: ByteSpan(segments.first()),
        )
    }

    /** `length[@offset]`. */
    private fun span(link: String, text: String): ByteSpan {
        val length = text.substringBefore('@').trim().toLongOrNull()?.takeIf { it > 0 } ?: throw ManifestRefused(UNREADABLE)
        return ByteSpan(link, text.substringAfter('@', "0").trim().toLongOrNull() ?: 0, length)
    }

    private fun isMaster(lines: List<String>) = lines.any { it.startsWith("#EXT-X-STREAM-INF") }

    private fun isEncrypted(lines: List<String>) = lines.any { line ->
        (line.startsWith("#EXT-X-KEY:") || line.startsWith("#EXT-X-SESSION-KEY:")) &&
            attributes(line)["METHOD"].let { it != null && !it.equals("NONE", ignoreCase = true) }
    }
}

internal object HlsText {
    private val ATTRIBUTE = Regex("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)")

    fun lines(text: String) = text.trimStart('\uFEFF').lines().map { it.trim() }

    fun attributes(line: String): Map<String, String> =
        ATTRIBUTE.findAll(line.substringAfter(':', "")).associate { it.groupValues[1] to it.groupValues[2].removeSurrounding("\"") }
}
