/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.json

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull

/**
 * A list as Subsonic servers write it: some send a single item without the brackets. An item that
 * can't be read (a song without an id) is left out instead of failing the whole list.
 */
internal class RowsSerializer<T>(private val row: KSerializer<T>) : KSerializer<List<T>> {
    private val list = ListSerializer(row)

    override val descriptor: SerialDescriptor = list.descriptor

    override fun serialize(encoder: Encoder, value: List<T>) = list.serialize(encoder, value)

    override fun deserialize(decoder: Decoder): List<T> {
        val input = decoder as? JsonDecoder ?: return list.deserialize(decoder)
        val rows = when (val element = input.decodeJsonElement()) {
            is JsonNull -> emptyList()
            is JsonArray -> element
            else -> listOf(element)
        }
        return rows.mapNotNull {
            try {
                input.json.decodeFromJsonElement(row, it)
            } catch (_: SerializationException) {
                null
            }
        }
    }
}
