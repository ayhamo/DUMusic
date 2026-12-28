/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

/** What the Automix overview shows of a transition besides the rest of its [TransitionPicture]. */
class TransitionOverview(
    /** What it covers, in seconds from the mix's start. */
    val start: Double,
    val end: Double,
    /** Every beat inside the mix, in seconds from its start; every fourth starts a bar. */
    val beats: List<Double>,
    val from: Side,
    val to: Side,
    /** The playing song is past this mix, which is the one for the next time. */
    val passed: Boolean,
    val placed: Boolean,
    /** What a drawing's length is counted in: "beat" or "sec". */
    val unit: String,
    val lines: List<Line>,
    /** Why the mix is like this, and what was asked for and couldn't be done; both in English. */
    val reason: String?,
    val warnings: List<String>,
    /** Why these two songs have no loop mix; null when they have one. */
    val noLoop: String?,
    /** The first song's second from which the mix is heard: where it starts, or where its tempo begins to change. */
    val heardFrom: Double,
    /** The build-up that Automix made is kept as the user's own: another length, beat match or place gives it back. */
    val buildUp: Boolean,
    /** Whether both songs are analysed. Without that the user's mix is shown as it plays, but can't be moved or drawn on. */
    val analysed: Boolean,
) {
    /** One song. */
    class Side(
        /** The three bands from 0 to 1, as loud as each column gets. Without them [mid] is the loudness alone. */
        val low: FloatArray,
        val mid: FloatArray,
        val high: FloatArray,
        /** Over the mix alone, from its start to its end. */
        val curves: List<Curve>,
        /** Song seconds per second of the mix. */
        val rate: Double,
        /** The bar the mix starts in, from 1; null without a grid, and for a place saved in seconds alone. */
        val bar: Int?,
        /** Where the song's bars start, and how long one is; 0 without a grid. */
        val firstBar: Double,
        val barSec: Double,
        /** The song seconds a move can reach. */
        val least: Double,
        val most: Double,
        /** How long after the mix's start the song comes in. */
        val lateSec: Double,
    )

    /** [heights]: 0 at the bottom, 1 at the top. */
    class Curve(val name: String, val heights: FloatArray)

    /**
     * A drawn curve of one song. [points]: seconds from the mix's start, and heights. [byHand]: false for a curve of
     * Automix's own that a change of another one kept as it was.
     */
    class Line(val curve: String, val lane: String, val outgoing: Boolean, val points: List<Pair<Double, Double>>, val byHand: Boolean)
}

/** What is known of an analysed song. [camelot] and [key] only when the key is certain enough. */
class SongFacts(val bpm: Double, val camelot: String?, val key: String?, val seconds: Double)

/** How far the analysis of a song is. */
class AnalysisProgress(val stage: Stage, val reason: String? = null) {
    /** [percent]: at the stage's start; nothing is counted inside one. */
    enum class Stage(val percent: Int) { WAITING(0), LOADING(0), MEASURING(15), FINDING(25), SAVING(95), FAILED(0), TOO_LONG(0) }
}

/**
 * How far the analysis of the queue is, or how the last one ended. [before] were analysed already and [now] are since; the
 * rest of the [done] could not be. [all] is 0 until every song is read, and never above [most].
 */
data class QueueAnalysis(
    val state: State,
    val before: Int = 0,
    val now: Int = 0,
    val failed: Int = 0,
    val tooLong: Int = 0,
    val all: Int = 0,
    val most: Int = 0,
    /** A mix is playing, and the analysis goes on after it. */
    val waiting: Boolean = false,
) {
    enum class State { IDLE, RUNNING, FINISHED, STOPPED }

    val done get() = before + now + failed + tooLong
}

/** A change to a curve drawn by hand. [curve] is one of [TransitionOverview.Line.curve]. */
sealed interface DrawingChange {
    /** Makes [lane]'s curves points, as they are now. */
    data class Start(val lane: String) : DrawingChange

    /** The whole curve anew: seconds from the mix's start, and heights. */
    data class Line(val curve: String, val outgoing: Boolean, val points: List<Pair<Double, Double>>) : DrawingChange

    data class Delete(val curve: String, val outgoing: Boolean, val index: Int) : DrawingChange

    /** Repeats what is drawn from [from] on for [length] until the mix's end, both in [TransitionOverview.unit]. */
    data class Repeat(val curve: String, val from: Double, val length: Double) : DrawingChange

    /** Takes back the last drawing, or what replaced one. */
    data object Undo : DrawingChange
}

enum class DrawingRefusal { TOO_MANY_POINTS, LAST_POINT }

/** How a song is moved: as many whole beats as are nearest, exactly, or by a nudge of 10 ms. */
enum class MoveStep { BEATS, FREE, NUDGE }

/** Why a song stopped short, or stayed where it was. */
enum class MoveHeld { PLAYED_ALREADY, ENDS_BEFORE_FIRST, STARTS_THERE, ENDS_BEFORE_NEXT, NUDGED_ENOUGH }
