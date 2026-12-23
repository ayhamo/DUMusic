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

import kotlinx.coroutines.CancellationException
import org.simpmusic.fork.addons.Addon
import org.simpmusic.fork.addons.AudioFormat
import org.simpmusic.fork.addons.Tier
import org.simpmusic.fork.addons.Transport
import org.simpmusic.fork.addons.net.AddonFailure
import org.simpmusic.fork.addons.net.Reply
import org.simpmusic.fork.addons.net.SafeGet
import org.simpmusic.fork.addons.pick.Quality
import org.simpmusic.fork.addons.protocol.StreamAnswer

/** What an offer turned out to be. */
internal sealed interface Checked {
    class Refused(val refusal: Refusal) : Checked

    class Good(
        val url: String,
        val format: AudioFormat,
        val representationId: String? = null,
        val durationSec: Double? = null,
        val sizeBytes: Long? = null,
        /** False when nothing could be read, and [format] is only the addon's word. */
        val verified: Boolean,
    ) : Checked
}

/** Reads a little of what an addon offers before it may play. */
internal class OfferCheck(private val http: SafeGet) {
    suspend fun check(addon: Addon, offer: StreamAnswer.Offer, songSec: Double?, slackSec: Double): Checked = try {
        if (offer.transport == Transport.FILE) file(addon, offer, songSec, slackSec) else manifest(addon, offer, songSec, slackSec)
    } catch (e: ManifestRefused) {
        Checked.Refused(Refusal(e.why))
    }

    // ── A file ──

    private suspend fun file(addon: Addon, offer: StreamAnswer.Offer, songSec: Double?, slackSec: Double): Checked {
        val first = try {
            part(addon, offer, offer.url, 0)
        } catch (e: AddonFailure) {
            // Slow or silent is not a verdict; a refused link or redirect is.
            if (e.kind != AddonFailure.Kind.DOWN) return Checked.Refused(Refusal(e.message.orEmpty()))
            return Checked.Good(offer.url, offer.format, verified = false)
        }
        if (first.status !in 200..299 && first.status != RANGE_REFUSED) return Checked.Refused(Refusal("file answered ${first.status}"))
        if (first.status == RANGE_REFUSED) return Checked.Good(offer.url, offer.format, verified = false)
        if (ManifestSniff.isManifest(first.header("Content-Type"), first.body)) return Checked.Refused(Refusal("a playlist, not a file"))

        val total = SizeCheck.totalBytes(first.status, first.header("Content-Range"), first.header("Content-Length"))
        val head = readOn(addon, offer, first)
        if (head is HeadRead.NotAudio) return Checked.Refused(Refusal(head.why))
        val info = (head as? HeadRead.Known)?.info
        val type = first.header("Content-Type").orEmpty().lowercase()
        CopyVerdict.refusal(
            offer.format,
            info?.codec,
            info?.video ?: (type.startsWith("video/") && type.substringBefore(';') !in AUDIO_CONTAINERS),
            info?.durationSec,
            songSec,
            slackSec,
        )?.let { return Checked.Refused(it) }

        val format = merge(offer.format, info, total)
        // The header's own length is better than a guess from the size, but a cut file can keep a whole one's header.
        SizeCheck.refusal(total, if (Quality.rank(format) > 0 && !format.atmos) Tier.LOSSLESS else format.tier, format.kbps, songSec, slackSec)
            ?.let { return Checked.Refused(Refusal(it, wrongFile = true)) }
        return Checked.Good(offer.url, format, null, info?.durationSec, total, verified = info?.codec != null)
    }

    /** Follows a header that stands further on: after a cover, or at the end of an MP4. */
    private suspend fun readOn(addon: Addon, offer: StreamAnswer.Offer, first: Reply): HeadRead {
        var at = 0L
        var head = FileHead.read(first.body)
        repeat(MORE_PARTS) {
            val further = head as? HeadRead.Further ?: return head
            at += further.offset
            val reply = try {
                part(addon, offer, offer.url, at)
            } catch (e: AddonFailure) {
                return HeadRead.Unknown
            }
            // A server that ignores ranges starts over from the first byte.
            if (reply.status != 206) return HeadRead.Unknown
            head = FileHead.read(reply.body)
        }
        return head
    }

    private fun merge(said: AudioFormat, info: FileInfo?, total: Long?): AudioFormat {
        if (info?.codec == null) return said
        val lossless = Quality.isLosslessCodec(info.codec)
        val average = if (total != null && info.durationSec != null) (total * 8 / info.durationSec / 1000).toInt() else null
        return AudioFormat(
            codec = if (said.atmos) said.codec ?: info.codec else info.codec,
            tier = if (lossless) Tier.LOSSLESS else said.tier?.takeIf { it != Tier.LOSSLESS },
            bitDepth = if (lossless) info.bitDepth ?: said.bitDepth else null,
            sampleRate = info.sampleRate ?: said.sampleRate,
            // Lossless has no bitrate to compare; for lossy the file's own, over the addon's word.
            kbps = if (lossless) null else info.kbps ?: average ?: said.kbps,
            channels = info.channels,
            atmos = said.atmos,
        )
    }

    // ── HLS and DASH ──

    private suspend fun manifest(addon: Addon, offer: StreamAnswer.Offer, songSec: Double?, slackSec: Double): Checked {
        val pick = read(addon, offer)
        val info = pick.head?.let { header(addon, offer, it) }
        val codec = info?.codec ?: pick.codec
        CopyVerdict.refusal(offer.format, codec, info?.video ?: false, pick.durationSec, songSec, slackSec)?.let { return Checked.Refused(it) }
        val real = FileInfo(codec, false, null, info?.bitDepth, info?.sampleRate ?: pick.sampleRate, info?.channels, pick.kbps)
        return Checked.Good(pick.url, merge(offer.format, real, null), pick.representationId, pick.durationSec, null, verified = codec != null)
    }

    private suspend fun read(addon: Addon, offer: StreamAnswer.Offer): ManifestPick {
        val links = ManifestLinks()
        val (at, text) = page(addon, offer, offer.url)
        val body = text.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        return try {
            when {
                body.startsWith("#EXTM3U") -> HlsRead(links, offer.format.atmos).read(at, body) { page(addon, offer, it) }
                ManifestSniff.isDash(body) -> DashRead(links, offer.format.atmos).read(at, body)
                else -> throw ManifestRefused(ManifestRefused.UNREADABLE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ManifestRefused) {
            throw e
        } catch (e: Exception) {
            // Whatever a malformed manifest makes a parser do, the next row is asked.
            throw ManifestRefused(ManifestRefused.UNREADABLE)
        } catch (e: StackOverflowError) {
            throw ManifestRefused(ManifestRefused.UNREADABLE)
        }
    }

    private suspend fun page(addon: Addon, offer: StreamAnswer.Offer, url: String): Pair<String, String> {
        val reply = try {
            http.get(url, headers(addon, offer), MANIFEST_BYTES, MANIFEST_MS)
        } catch (e: AddonFailure) {
            throw ManifestRefused(if (e.kind == AddonFailure.Kind.DOWN) ManifestRefused.UNREADABLE else e.message.orEmpty())
        }
        if (reply.status !in 200..299 || reply.truncated) throw ManifestRefused(ManifestRefused.UNREADABLE)
        return reply.url to reply.body.toString(Charsets.UTF_8)
    }

    /** What the first audio bytes are. MPEG-TS can't carry a lossless song, so it is as good as AAC. */
    private suspend fun header(addon: Addon, offer: StreamAnswer.Offer, span: ByteSpan): FileInfo? {
        val reply = try {
            part(addon, offer, span.url, span.offset, span.length)
        } catch (e: AddonFailure) {
            if (e.kind != AddonFailure.Kind.DOWN) throw ManifestRefused(e.message.orEmpty())
            return null
        }
        if (reply.status !in 200..299 || (reply.status == 200 && span.offset > 0)) return null
        val b = Bytes(reply.body)
        if (b.size > TS_PACKET && b.u8(0) == TS_SYNC && b.u8(TS_PACKET) == TS_SYNC) return FileInfo(codec = "aac")
        return (FileHead.read(reply.body) as? HeadRead.Known)?.info
    }

    // ── Requests ──

    /** A range of the file, asked once more when the server stumbles. */
    private suspend fun part(addon: Addon, offer: StreamAnswer.Offer, url: String, from: Long, length: Long? = null): Reply {
        val bytes = minOf(length ?: PART_BYTES, PART_BYTES)
        val headers = headers(addon, offer) + ("Range" to "bytes=$from-${from + bytes - 1}")
        val reply = http.get(url, headers, bytes.toInt(), PART_MS)
        return if (reply.status >= 500 || reply.status == 408) http.get(url, headers, bytes.toInt(), PART_MS) else reply
    }

    private fun headers(addon: Addon, offer: StreamAnswer.Offer) =
        offer.headers + mapOf("User-Agent" to addon.userAgent, "Accept-Encoding" to "identity")

    private companion object {
        const val PART_BYTES = 65_536L
        const val PART_MS = 4_000L
        const val MORE_PARTS = 2
        const val MANIFEST_BYTES = 2 * 1024 * 1024
        const val MANIFEST_MS = 30_000L
        const val RANGE_REFUSED = 416
        const val TS_PACKET = 188
        const val TS_SYNC = 0x47

        /** Servers call an .m4a or .webm a video by its extension alone; its header decides. */
        val AUDIO_CONTAINERS = setOf("video/mp4", "video/webm", "video/ogg", "video/quicktime", "video/mjpeg")
    }
}
