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
