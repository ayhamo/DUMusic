/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.http

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

internal val SpotifyJson = Json { ignoreUnknownKeys = true }

internal fun parseObject(text: String): JsonObject = try {
    SpotifyJson.parseToJsonElement(text) as? JsonObject
} catch (_: SerializationException) {
    null
} ?: throw SpotifyException.UnknownAnswer("no JSON object")

// Readers that give null for a missing, null or differently shaped field.
internal fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject
internal fun JsonObject.path(vararg names: String): JsonObject? = names.fold(this as JsonObject?) { at, name -> at?.obj(name) }
internal fun JsonObject.array(name: String): List<JsonElement> = (this[name] as? JsonArray).orEmpty()
internal fun JsonObject.objects(name: String): List<JsonObject> = array(name).filterIsInstance<JsonObject>()
internal fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
internal fun JsonObject.bool(name: String): Boolean? = (this[name] as? JsonPrimitive)?.booleanOrNull
internal fun JsonObject.long(name: String): Long? = (this[name] as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }
