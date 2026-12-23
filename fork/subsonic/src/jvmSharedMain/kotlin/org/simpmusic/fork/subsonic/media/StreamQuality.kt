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
