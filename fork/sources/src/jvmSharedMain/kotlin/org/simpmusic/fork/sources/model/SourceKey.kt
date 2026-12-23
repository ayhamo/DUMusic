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
package org.simpmusic.fork.sources.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Names one song, album, artist, playlist, genre, cover or radio station of one source, the same after every restart.
 *
 * As text it is `own:song:<source>:<item>`, ready for a queue, a database or a playlist. It can't be
 * mistaken for a YouTube id: those are letters, digits, `-` and `_` only, and this always has colons.
 * [item] is the source's own id or path; the text has it percent-encoded, so there is no slash in it.
 */
@Serializable(SourceKeySerializer::class)
data class SourceKey(val source: String, val kind: ItemKind, val item: String) {
    init {
        require(source.isNotEmpty() && source.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) { "Not a source id" }
        require(item.isNotEmpty()) { "A key needs an item" }
    }

    override fun toString(): String = "$PREFIX${kind.code}:$source:${percentEncode(item)}"

    companion object {
        private const val PREFIX = "own:"

        fun isOwn(text: String): Boolean = parse(text) != null

        /** The key [text] stands for, or null when it is something else, such as a YouTube id. */
        fun parse(text: String): SourceKey? {
            if (!text.startsWith(PREFIX)) return null
            val parts = text.removePrefix(PREFIX).split(':')
            if (parts.size != 3) return null
            val kind = ItemKind.entries.find { it.code == parts[0] } ?: return null
            val item = percentDecode(parts[2]) ?: return null
            return runCatching { SourceKey(parts[1], kind, item) }.getOrNull()
        }
    }
}

enum class ItemKind(internal val code: String) {
    Song("song"),
    Album("album"),
    Artist("artist"),
    Playlist("playlist"),
    Genre("genre"),
    Cover("cover"),
    Radio("radio"),
}

internal object SourceKeySerializer : KSerializer<SourceKey> {
    override val descriptor = PrimitiveSerialDescriptor("SourceKey", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: SourceKey) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): SourceKey =
        requireNotNull(SourceKey.parse(decoder.decodeString())) { "Not a source key" }
}

private fun percentEncode(text: String): String = buildString {
    for (byte in text.encodeToByteArray()) {
        val char = (byte.toInt() and 0xff).toChar()
        if (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in "-_.") {
            append(char)
        } else {
            append('%').append((byte.toInt() and 0xff).toString(16).uppercase().padStart(2, '0'))
        }
    }
}

private fun percentDecode(text: String): String? {
    val bytes = ArrayList<Byte>(text.length)
    var at = 0
    while (at < text.length) {
        if (text[at] == '%') {
            if (at + 3 > text.length) return null
            bytes += (text.substring(at + 1, at + 3).toIntOrNull(16) ?: return null).toByte()
            at += 3
        } else {
            bytes += text[at++].code.toByte()
        }
    }
    return bytes.toByteArray().decodeToString()
}
