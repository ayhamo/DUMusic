/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay

import android.media.MediaCodecList
import org.simpmusic.fork.addons.check.Decoders

/**
 * What the phone's own decoders play. Dolby's are licensed, so they come with some phones (Samsung's
 * `c2.dolby.eac3.decoder`) and not with others; the app brings none.
 */
internal object PhoneDecoders : Decoders {
    private val types: Set<String> by lazy {
        // Only the regular ones: the player is given no others.
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filterNot { it.isEncoder }.flatMapTo(HashSet()) { info -> info.supportedTypes.map { it.lowercase() } }
    }

    override fun canPlay(mime: String): Boolean = mime in types
}
