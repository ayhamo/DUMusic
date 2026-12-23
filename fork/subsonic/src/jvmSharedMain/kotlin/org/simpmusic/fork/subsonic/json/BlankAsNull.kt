/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.json

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** Navidrome writes an unknown text as `""`; here it is null, like one that isn't sent at all. */
@OptIn(ExperimentalSerializationApi::class)
internal object BlankAsNull : KSerializer<String?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("org.simpmusic.fork.subsonic.BlankAsNull", PrimitiveKind.STRING).nullable

    override fun serialize(encoder: Encoder, value: String?) =
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)

    override fun deserialize(decoder: Decoder): String? =
        if (decoder.decodeNotNullMark()) decoder.decodeString().takeIf { it.isNotBlank() } else decoder.decodeNull()
}
