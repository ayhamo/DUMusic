/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import com.maxrave.domain.fork.TransitionOverview
import com.maxrave.domain.fork.TransitionPicture

/** Whether two answers show the same: the same picture again would end a drag that goes on. */
internal fun isSamePicture(a: TransitionPicture?, b: TransitionPicture?): Boolean {
    if (a == null || b == null) return a === b
    return a.settings() == b.settings() && a.overview.shown() == b.overview.shown() &&
        isSameSide(a.overview.from, b.overview.from) && isSameSide(a.overview.to, b.overview.to)
}

private fun TransitionPicture.settings(): List<Any?> =
    listOf(kind, bars, fromBpm, toBpm, seconds, fromSec, toSec, preset, length, beatMatch, locked) + shapes.map { Triple(it.lane, it.now, it.names) }

private fun TransitionOverview.shown(): List<Any?> =
    listOf(start, end, beats, passed, placed, unit, reason, warnings, noLoop, heardFrom, buildUp, analysed) +
        lines.map { listOf(it.curve, it.lane, it.outgoing, it.points, it.byHand) }

private fun isSameSide(a: TransitionOverview.Side, b: TransitionOverview.Side): Boolean =
    a.place() == b.place() && a.low.contentEquals(b.low) && a.mid.contentEquals(b.mid) && a.high.contentEquals(b.high) &&
        a.curves.size == b.curves.size &&
        a.curves.zip(b.curves).all { (one, other) -> one.name == other.name && one.heights.contentEquals(other.heights) }

private fun TransitionOverview.Side.place(): List<Any?> = listOf(rate, bar, firstBar, barSec, least, most, lateSec)
