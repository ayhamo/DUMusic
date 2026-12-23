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
package com.maxrave.fork.canvas

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// Reading YouTube's answers: a missing step is null, never an error.

internal fun JsonElement?.field(name: String): JsonElement? = (this as? JsonObject)?.get(name)

internal fun JsonElement?.at(vararg path: String): JsonElement? = path.fold(this) { element, name -> element.field(name) }

internal fun JsonElement?.text(name: String): String? = (field(name) as? JsonPrimitive)?.contentOrNull

/** Every object called [name], in the answer's order. */
internal fun JsonElement?.all(name: String): List<JsonObject> =
    when (this) {
        is JsonObject -> (this[name] as? JsonObject)?.let { listOf(it) } ?: values.flatMap { it.all(name) }
        is JsonArray -> flatMap { it.all(name) }
        else -> emptyList()
    }

/** The first text called [name] anywhere inside. */
internal fun JsonElement?.first(name: String): String? =
    when (this) {
        is JsonObject -> text(name) ?: values.firstNotNullOfOrNull { it.first(name) }
        is JsonArray -> firstNotNullOfOrNull { it.first(name) }
        else -> null
    }
