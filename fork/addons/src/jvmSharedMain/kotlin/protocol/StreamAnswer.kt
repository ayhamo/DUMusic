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
package org.simpmusic.fork.addons.protocol

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.simpmusic.fork.addons.AudioFormat
import org.simpmusic.fork.addons.Tier
import org.simpmusic.fork.addons.Transport
import org.simpmusic.fork.addons.net.Links

/** What an addon says about the file it offers, before anything of it was read (rulebook §4). */
internal sealed interface StreamAnswer {
    /** @param nothing the addon has no file at all, as opposed to one that can't be used. */
    class Miss(val why: String, val nothing: Boolean = false) : StreamAnswer

    class Offer(
        val url: String,
        val transport: Transport,
        val format: AudioFormat,
        val headers: Map<String, String>,
        val cached: Boolean,
    ) : StreamAnswer {
        override fun toString() = "Offer(${Links.shownHost(url)}, ${format.summary})"
    }

    companion object {
        private val HLS = Regex("(?<![a-z0-9_])(hls|m3u8)(?![a-z0-9_])|mpegurl")
        private val DASH = Regex("(?<![a-z0-9_])(dash|mpd)(?![a-z0-9_])|dash\\+xml")
        private val AUDIO_FILE = Regex("\\.(flac|mp3|m4a|aac|ogg|oga|opus|wav|aiff?|alac)$")
        private val CONTAINER = Regex("flac|wav|mp3|aiff")
        private val HEADER_NAME = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")
        private val HEADER_VALUE = Regex("[\\t\\x20-\\x7e]*")
        /** One browser User-Agent goes out for everyone, and ranges and encodings are the player's. */
        private val OUR_HEADERS = setOf("user-agent", "range", "accept-encoding")

        /**
         * @param atmosRow the answer is to an Atmos row that was wanted. Otherwise Atmos is a miss: it is
         *   another mix than the one the row promised.
         */
        fun read(o: JsonObject, cachedMarker: String = "cached", atmosRow: Boolean = false): StreamAnswer {
            val link = o["url"].text().trim()
            val error = o["error"].text()
            if (link.isEmpty() || error.isNotBlank()) return Miss(Links.scrub(error).take(120).ifBlank { "no url" }, nothing = true)
            Links.refusal(link)?.let { return Miss(it) }
            val url = link.toHttpUrlOrNull() ?: return Miss("not a usable link")
            if (isEncrypted(o)) return Miss("encrypted")

            val quality = listOf("quality", "streamQuality", "audioQuality").map { o[it].text() }.filter { it.isNotBlank() }.joinToString(" ")
            val format = o["format"].text()
            val codec = o["codec"].text().ifBlank { o["fileCodec"].text() }.trim().lowercase()
            val modes = listOf(codec, format, quality, o["audioMode"].text()) + o["audioModes"].items().map { it.text() }
            val atmos = Atmos.isNamedIn(modes) || (atmosRow && Atmos.isAtmosCodec(codec))
            if (atmos && !atmosRow) return Miss("atmos")

            // Never the link itself: its host, path or key can read as anything.
            val container = o["container"].text().ifBlank { o["containerFormat"].text() }.lowercase()
            val mime = o["mimeType"].text().substringBefore(';').trim().lowercase()
            val stated = listOf(format, quality, codec, container, mime, o["manifest"].text(), o["mediaType"].text())
                .joinToString(" ").lowercase()
            val transport = transport(url, stated)
            val tier = Tier.of("$format $quality $codec")
            return Offer(
                url = link,
                transport = transport,
                format = AudioFormat(
                    codec = codec.ifEmpty { null } ?: impliedCodec(url, container, mime, tier, transport),
                    tier = tier,
                    bitDepth = o["bitDepth"].number()?.toInt()?.takeIf { it > 0 } ?: QualityText.bitDepth(stated),
                    sampleRate = o["sampleRate"].number()?.takeIf { it > 0 }?.let { if (it < 1000) it * 1000 else it }?.toInt()
                        ?: QualityText.sampleRate(stated),
                    kbps = kbps(o, stated, tier),
                    atmos = atmos,
                ),
                headers = headers(o["headers"] as? JsonObject),
                cached = o[cachedMarker].flag() ?: false,
            )
        }

        private fun isEncrypted(o: JsonObject): Boolean {
            val said = o["encrypted"] ?: return false
            if (said is JsonNull) return false
            if (said is JsonObject) return true
            return said.text().trim().lowercase() !in setOf("", "false", "none")
        }

        private fun transport(url: HttpUrl, stated: String): Transport {
            val path = url.encodedPath.lowercase()
            return when {
                path.endsWith(".m3u8") || HLS.containsMatchIn(stated) -> Transport.HLS
                path.endsWith(".mpd") || DASH.containsMatchIn(stated) -> Transport.DASH
                else -> Transport.FILE
            }
        }

        private fun impliedCodec(url: HttpUrl, container: String, mime: String, tier: Tier?, transport: Transport): String? {
            CONTAINER.find(container)?.let { return it.value }
            if (mime.startsWith("audio/")) return mime.substringAfter('/').removePrefix("x-").let { if (it == "mpeg") "mp3" else it }
            if (tier == Tier.LOSSLESS) return "flac"
            return if (transport == Transport.FILE) AUDIO_FILE.find(url.encodedPath.lowercase())?.groupValues?.get(1) else null
        }

        /** Addons write kbps and bit/s alike; no song runs over 3000 kbps in a lossy format. */
        private fun kbps(o: JsonObject, stated: String, tier: Tier?): Int? {
            val said = o["bitrate"].number()?.takeIf { it > 0 }?.let { if (it > 3000) it / 1000 else it }?.toInt()
            return said ?: QualityText.kbps(stated) ?: when (tier) {
                Tier.HIGH -> 320
                Tier.LOW -> 128
                else -> null
            }
        }

        private fun headers(o: JsonObject?): Map<String, String> = o.orEmpty().filter { (name, value) ->
            HEADER_NAME.matches(name) && name.lowercase() !in OUR_HEADERS && value.text().let { it.isNotEmpty() && HEADER_VALUE.matches(it) }
        }.mapValues { it.value.text() }
    }
}
