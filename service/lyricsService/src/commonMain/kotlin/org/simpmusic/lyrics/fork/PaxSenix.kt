/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

import com.maxrave.domain.extension.decodeHtmlEntities
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val FIELDS = listOf("content", "ttmlContent", "ttml", "lyrics")

/** The Apple Music file (TTML) in an answer of PaxSenix: the answer itself, or a field of its JSON, sometimes escaped. */
internal fun paxSenixTtml(answer: String): String? {
    val json = runCatching { Json.parseToJsonElement(answer) }.getOrNull() as? JsonObject
    val texts = if (json == null) listOf(answer) else FIELDS.mapNotNull { (json[it] as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }
    return texts
        .map { if (it.trimStart().startsWith("&lt;")) decodeHtmlEntities(it) else it }
        .firstOrNull { "<tt" in it }
}
