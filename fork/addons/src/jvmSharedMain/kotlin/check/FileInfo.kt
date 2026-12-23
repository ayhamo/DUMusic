package org.simpmusic.fork.addons.check

/** What a file's own header says it is. Null: not said there. */
internal data class FileInfo(
    val codec: String? = null,
    val video: Boolean = false,
    val durationSec: Double? = null,
    val bitDepth: Int? = null,
    val sampleRate: Int? = null,
    val channels: Int? = null,
    val kbps: Int? = null,
)

internal sealed interface HeadRead {
    class Known(val info: FileInfo) : HeadRead

    /** The part that says it starts at this byte, counted from the start of the bytes read. */
    class Further(val offset: Long) : HeadRead

    /** Certainly no audio file. */
    class NotAudio(val why: String) : HeadRead

    data object Unknown : HeadRead
}
