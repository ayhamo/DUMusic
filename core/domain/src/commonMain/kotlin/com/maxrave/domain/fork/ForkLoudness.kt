/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

/**
 * Even loudness: how far one song is turned down so all songs play at one level.
 *
 * YouTube's `loudnessDb` says how much louder (or quieter) than its own reference a song is. A quiet
 * song is left alone: raising it could push its peaks past full scale.
 */
object ForkLoudness {
    /** No song is this much too loud; a larger figure is a mistake in the data. */
    const val MAX_CUT_DB = 15f

    /**
     * ReplayGain brings a song to -18 LUFS, and the reference of YouTube Music's `loudnessDb` is at -7: ten songs,
     * measured against their own sound on 2027-01-02, were all within 0.2 dB of that.
     */
    private const val REPLAY_GAIN_BELOW_DB = 11.0

    /** What YouTube would say of a song that a file or server gives [replayGainDb] for. */
    fun ofReplayGain(replayGainDb: Double): Float = (-replayGainDb - REPLAY_GAIN_BELOW_DB).toFloat()

    /** The song's gain in dB, 0 or below. 0 when its loudness is unknown. */
    fun gainDb(loudnessDb: Float?): Float {
        if (loudnessDb == null || !loudnessDb.isFinite() || loudnessDb <= 0f) return 0f
        return -minOf(loudnessDb, MAX_CUT_DB)
    }
}
