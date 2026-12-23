/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork.own

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ForwardingSeekMap
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SniffFailure

/** Adds the length to a song that is converted while it plays: its bytes don't tell, but the server's list did. */
@UnstableApi
internal class KnownDuration(
    private val inner: Extractor,
    private val durationUs: Long,
) : Extractor {
    override fun init(output: ExtractorOutput) =
        inner.init(
            object : ExtractorOutput by output {
                override fun seekMap(seekMap: SeekMap) = output.seekMap(if (seekMap.durationUs == C.TIME_UNSET) WithDuration(seekMap) else seekMap)
            },
        )

    private inner class WithDuration(
        map: SeekMap,
    ) : ForwardingSeekMap(map) {
        override fun getDurationUs() = this@KnownDuration.durationUs
    }

    override fun sniff(input: ExtractorInput): Boolean = inner.sniff(input)

    override fun getSniffFailureDetails(): List<SniffFailure> = inner.sniffFailureDetails

    override fun read(
        input: ExtractorInput,
        seekPosition: PositionHolder,
    ): Int = inner.read(input, seekPosition)

    override fun seek(
        position: Long,
        timeUs: Long,
    ) = inner.seek(position, timeUs)

    override fun release() = inner.release()

    override fun getUnderlyingImplementation(): Extractor = inner.underlyingImplementation
}
