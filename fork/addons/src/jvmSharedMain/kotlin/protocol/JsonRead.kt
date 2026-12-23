/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Addons are written by many hands: a stray type costs one field, never the whole answer.

internal val LenientJson = Json { isLenient = true; ignoreUnknownKeys = true }

private val NUMBER = Regex("""^[ \t]*([+-]?(?:[0-9]+\.?[0-9]*|\.[0-9]+)(?:[eE][+-]?[0-9]+)?)""")

internal fun JsonElement?.text(): String = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content.orEmpty()

internal fun JsonElement?.number(): Double? =
    NUMBER.find(text())?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it.isFinite() }

/** A switch however it is written; null for anything that isn't one (rulebook §2, "Flags"). */
internal fun JsonElement?.flag(): Boolean? = when (text().trim().lowercase()) {
    "1", "true", "yes", "on" -> true
    "0", "false", "no", "off" -> false
    else -> (this as? JsonPrimitive)?.takeIf { !it.isString }?.number()?.let { it != 0.0 }
}

internal fun JsonElement?.items(): List<JsonElement> = (this as? JsonArray).orEmpty()

internal fun JsonElement?.objects(): List<JsonObject> = items().filterIsInstance<JsonObject>()
