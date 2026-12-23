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
package org.simpmusic.fork.subsonic.media

import org.simpmusic.fork.subsonic.http.Param
import org.simpmusic.fork.subsonic.http.params

sealed class StreamQuality(internal val params: List<Param>) {
    /** The file as it is: FLAC stays FLAC. */
    data object Original : StreamQuality(params("format" to "raw"))

    /**
     * Converted by the server while it plays. [format] is one the server has a converter for (`opus`,
     * `mp3`, `aac`), null for its own choice; [maxBitRate] is in kbit/s.
     */
    data class Converted(val format: String?, val maxBitRate: Int) :
        StreamQuality(params("format" to format, "maxBitRate" to maxBitRate))
}
