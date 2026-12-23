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
