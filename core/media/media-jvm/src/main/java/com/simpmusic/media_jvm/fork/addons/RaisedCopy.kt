/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.addons

import java.util.Locale
import kotlin.math.pow

/**
 * Raises a quiet copy by [gainDb] as the phone's Leveler does: the moment a peak of any channel would pass the ceiling,
 * all channels are turned down to meet it, and come back 30 ms after the last peak that needed it, so that the waves of
 * a deep bass keep their shape. mpv's own volume above 100 only multiplies: the peaks would clip. An `aeval` because the Linux libmpv has no limiter, and this one adds no delay.
 * Checked with ffmpeg: the same samples as the Leveler's.
 */
internal fun raisedCopyGraph(gainDb: Double): String {
    val gain = "%.5f".format(Locale.ROOT, 10.0.pow(gainDb / 20))
    // one or two channels, as nearly every copy has, take far less than eight looks at each sample
    val all = (0 until CHANNELS).map { "abs(val(min($it,nb_in_channels-1)))" }.reduce { a, b -> "max($a,$b)" }
    val peak = "if(gt(nb_in_channels,2),$all,max(abs(val(0)),abs(val(nb_in_channels-1))))"
    // 0: how far it is turned down, 1: the raised peak, 2: the last sample it stays down for
    return "aeval=exprs='if(gt(n,ld(2)),st(0,ld(0)*exp(-1/($RELEASE_SEC*s))));st(1,$gain*$peak);" +
        "if(gt(ld(1)*(1-ld(0)),$NEAR),st(2,n+floor($HOLD_SEC*s)));" +
        "if(gt(ld(1)*(1-ld(0)),$CEILING),st(0,1-$CEILING/ld(1)));val(ch)*$gain*(1-ld(0))':c=same"
}

private const val CHANNELS = 8
private const val CEILING = 0.98
private const val NEAR = "0.9702" // 99 % of the ceiling
private const val HOLD_SEC = 0.03
private const val RELEASE_SEC = 0.1
