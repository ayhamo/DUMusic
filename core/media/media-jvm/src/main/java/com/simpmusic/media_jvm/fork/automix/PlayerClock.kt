/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

/**
 * How far mpv's `audio-pts` is behind the sound, in seconds, for a player that raises the sample rate from [from] to [to].
 * It counts what its resampler holds as not heard yet, 43 samples with the filter MpvPlayer asks for. A mix is a 44.1 kHz
 * file and most songs are 48 kHz, so on a 48 kHz output the two ran 0.98 ms apart (recorded 2026-12-28).
 */
internal fun clockLateSec(from: Double, to: Double): Double = if (from > 0 && to > from) HELD_SAMPLES / from else 0.0

private const val HELD_SAMPLES = 43.2
