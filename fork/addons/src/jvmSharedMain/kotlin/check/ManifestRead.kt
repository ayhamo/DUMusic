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

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.simpmusic.fork.addons.net.Links

/** The one stream of an HLS or DASH answer that is to be played. */
internal class ManifestPick(
    /** The media playlist chosen, or the MPD. */
    val url: String,
    val representationId: String? = null,
    val durationSec: Double? = null,
    val codec: String? = null,
    val kbps: Int? = null,
    val sampleRate: Int? = null,
    /** Where the audio's own header can be read: the init segment, or the first segment. */
    val head: ByteSpan? = null,
)

/** A part of a file; the whole of it without [length]. */
internal class ByteSpan(val url: String, val offset: Long = 0, val length: Long? = null)

/** Ends the reading of a manifest that can't be played, with the reason the row is refused for. */
internal class ManifestRefused(val why: String) : Exception(why) {
    companion object {
        const val ENCRYPTED = "encrypted"
        const val LIVE = "live"
        const val INITS = "more than one init segment"
        const val PERIODS = "more than one Period"
        const val DOLBY_ONLY = "Dolby only"
        const val NOT_ATMOS = "not Atmos"
        const val UNREADABLE = "unreadable"
    }
}

/** Judges every link of a manifest by the rule for the addon's own links. */
internal class ManifestLinks {
    fun resolve(at: String, ref: String): String {
        val link = at.toHttpUrlOrNull()?.resolve(ref)?.toString() ?: throw ManifestRefused(Links.NOT_HTTPS)
        Links.refusal(link)?.let { throw ManifestRefused(it) }
        return link
    }
}

/** Codec strings as manifests write them (RFC 6381). */
internal object ManifestCodecs {
    private val VIDEO = listOf("avc", "hvc", "hev", "dvh", "vp08", "vp8", "vp09", "vp9", "av01", "mp4v")

    fun split(codecs: String?): List<String> = codecs.orEmpty().split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }

    fun isVideo(codec: String) = VIDEO.any { codec.startsWith(it) }

    fun audio(codecs: List<String>) = codecs.filterNot(::isVideo)

    /** Whether a stream with these audio codecs is one to choose from. Unstated codecs may be anything. */
    fun fits(audio: List<String>, atmos: Boolean) = audio.isEmpty() || audio.any { CopyVerdict.isDolby(it) == atmos }

    fun plain(codec: String?): String? = when {
        codec == null -> null
        codec == "mp4a.69" || codec == "mp4a.6b" || codec == "mp4a.40.34" -> "mp3"
        codec.startsWith("mp4a") -> "aac"
        else -> codec
    }
}
