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
