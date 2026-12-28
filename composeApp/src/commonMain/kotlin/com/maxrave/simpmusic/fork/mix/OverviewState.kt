/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import com.maxrave.domain.fork.MixOverview
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionPicture

/** What the overview shows. */
internal data class OverviewState(
    /** False until the player was asked; without an [overview] nothing plays then. */
    val answered: Boolean = false,
    val overview: MixOverview? = null,
    /** The overview's, but the same object for as long as nothing in it changed. */
    val picture: TransitionPicture? = null,
    /** The mix is what is heard. */
    val heard: Boolean = false,
    val preview: Preview = Preview.NONE,
    /** The player is about to go to shortly before the mix. */
    val hearing: Boolean = false,
    val moving: Moving? = null,
    /** The curve that is drawn, and the point of it that was tapped. */
    val line: String? = null,
    val point: CurvePoint? = null,
    val customize: Boolean = false,
    /** Where the part to repeat starts and how long it is. */
    val repeatFrom: Double = 0.0,
    val repeatEvery: Double = 2.0,
    val said: Said? = null,
    /** The songs were moved by 10 ms last, which only shows to the millisecond. */
    val isNudged: Boolean = false,
    /** There was something to tell of the analysis, so its row keeps its room. */
    val hasTold: Boolean = false,
    /** What became of the queue's order. */
    val ordered: Said? = null,
    val sorting: Boolean = false,
    val canSort: Boolean = false,
    val canRestore: Boolean = false,
    val asked: Asked? = null,
) {
    enum class Preview { NONE, PREPARING, PLAYING }

    /** What waits for a yes, because it replaces a drawing. */
    data class Asked(val change: TransitionChange, val several: Boolean)

    val pair get() = overview?.pair
    val steps get() = overview?.steps ?: 0
    val edited get() = overview?.edited == true
    val canUndo get() = overview?.canUndo == true

    /** The curve that a finger draws now; without one it moves the songs. */
    val drawn get() = line.takeIf { picture != null && picture.kind != "loop" && picture.overview.analysed }

    /** Whether the drawing's tools are there: with a line taken up or something drawn, or to begin with under Customize. */
    val hasTools
        get() =
            picture != null && picture.kind != "loop" && picture.overview.analysed &&
                (line != null || picture.overview.lines.any { it.byHand || customize })

    /** Whether there is a mix to go to or to play by itself. */
    val canPreview
        get() = picture != null && picture.overview.analysed && picture.preset != "none" && !(steps == 0 && picture.overview.passed)

    /** The one line about the mix. */
    fun remark(): Said? =
        when {
            picture == null -> said ?: overview?.unsaved?.let(::unsaved)
            moving != null -> places(picture, moving)
            said != null -> said
            overview?.unsaved != null -> overview.unsaved?.let(::unsaved)
            isNudged -> nudged(picture)
            else -> note(picture, edited, heard)
        }

    /** The player is so close to the mix, at [at], that the button on the window is its own. */
    fun isNear(at: Double?): Boolean {
        if (picture == null || at == null || preview != Preview.NONE) return false
        // The tempo may begin to change before the mix starts, and that is heard.
        val ramp = (picture.fromSec - picture.overview.heardFrom) / picture.overview.from.rate
        return at + ramp > -NEAR_SEC
    }

    /** With the answer [next]; [anew]: something was done to the picture, so it starts anew even if it is the same. */
    fun after(next: MixOverview?, anew: Boolean): OverviewState {
        val isOther = pair != next?.pair
        val isSame = !anew && !isOther && isSamePicture(picture, next?.picture)
        val now = if (isSame) picture else next?.picture
        val state =
            copy(
                answered = true,
                overview = next,
                picture = now,
                moving = moving.takeIf { isSame },
                hasTold = (!isOther && hasTold) || next?.progress != null,
            )
        // What was said and done was about two other songs.
        if (isOther) return state.copy(line = null, point = null, said = null, isNudged = false, asked = null)
        val lines = now?.overview?.lines ?: return state
        val taken = line?.takeIf { name -> lines.any { it.curve == name } }
        val held =
            point?.takeIf { at ->
                at.curve == taken && lines.any { it.curve == at.curve && it.outgoing == at.outgoing && at.index in it.points.indices }
            }
        return state.copy(line = taken, point = held)
    }

    private companion object {
        const val NEAR_SEC = 25.0
    }
}
