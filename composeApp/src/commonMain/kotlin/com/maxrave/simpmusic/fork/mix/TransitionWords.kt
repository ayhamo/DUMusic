/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import com.maxrave.domain.fork.AnalysisProgress
import com.maxrave.domain.fork.BestMixResult
import com.maxrave.domain.fork.DrawingRefusal
import com.maxrave.domain.fork.MixImport
import com.maxrave.domain.fork.MixOverview
import com.maxrave.domain.fork.MixesUnsaved
import com.maxrave.domain.fork.MoveHeld
import com.maxrave.domain.fork.QueueAnalysis
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionOverview
import com.maxrave.domain.fork.TransitionPicture
import com.maxrave.domain.fork.addons.ComingCopy
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.automix_ov_addons
import simpmusic.composeapp.generated.resources.automix_ov_already_saved
import simpmusic.composeapp.generated.resources.automix_ov_analysing_next
import simpmusic.composeapp.generated.resources.automix_ov_analysing_this
import simpmusic.composeapp.generated.resources.automix_ov_at_bar
import simpmusic.composeapp.generated.resources.automix_ov_auto_is
import simpmusic.composeapp.generated.resources.automix_ov_copy_addon
import simpmusic.composeapp.generated.resources.automix_ov_copy_fitting
import simpmusic.composeapp.generated.resources.automix_ov_copy_getting
import simpmusic.composeapp.generated.resources.automix_ov_copy_lossless
import simpmusic.composeapp.generated.resources.automix_ov_copy_ready_addon
import simpmusic.composeapp.generated.resources.automix_ov_copy_ready_lossless
import simpmusic.composeapp.generated.resources.automix_ov_copy_switching
import simpmusic.composeapp.generated.resources.automix_ov_drag_touch
import simpmusic.composeapp.generated.resources.automix_ov_failed_next
import simpmusic.composeapp.generated.resources.automix_ov_failed_this
import simpmusic.composeapp.generated.resources.automix_ov_fault
import simpmusic.composeapp.generated.resources.automix_ov_fewer_bars
import simpmusic.composeapp.generated.resources.automix_ov_held
import simpmusic.composeapp.generated.resources.automix_ov_held_first_ends
import simpmusic.composeapp.generated.resources.automix_ov_held_next_ends
import simpmusic.composeapp.generated.resources.automix_ov_held_nudges
import simpmusic.composeapp.generated.resources.automix_ov_held_played
import simpmusic.composeapp.generated.resources.automix_ov_held_starts
import simpmusic.composeapp.generated.resources.automix_ov_imported
import simpmusic.composeapp.generated.resources.automix_ov_is_kept
import simpmusic.composeapp.generated.resources.automix_ov_is_locked
import simpmusic.composeapp.generated.resources.automix_ov_kept_mine
import simpmusic.composeapp.generated.resources.automix_ov_last_point
import simpmusic.composeapp.generated.resources.automix_ov_late_by
import simpmusic.composeapp.generated.resources.automix_ov_live
import simpmusic.composeapp.generated.resources.automix_ov_mix_in
import simpmusic.composeapp.generated.resources.automix_ov_mixing
import simpmusic.composeapp.generated.resources.automix_ov_no_loop
import simpmusic.composeapp.generated.resources.automix_ov_not_written
import simpmusic.composeapp.generated.resources.automix_ov_nothing_next
import simpmusic.composeapp.generated.resources.automix_ov_nothing_plays
import simpmusic.composeapp.generated.resources.automix_ov_paused
import simpmusic.composeapp.generated.resources.automix_ov_places
import simpmusic.composeapp.generated.resources.automix_ov_plain
import simpmusic.composeapp.generated.resources.automix_ov_planned_later
import simpmusic.composeapp.generated.resources.automix_ov_planning
import simpmusic.composeapp.generated.resources.automix_ov_queue_before
import simpmusic.composeapp.generated.resources.automix_ov_queue_done
import simpmusic.composeapp.generated.resources.automix_ov_queue_failed
import simpmusic.composeapp.generated.resources.automix_ov_queue_finished
import simpmusic.composeapp.generated.resources.automix_ov_queue_most
import simpmusic.composeapp.generated.resources.automix_ov_queue_now
import simpmusic.composeapp.generated.resources.automix_ov_queue_reading
import simpmusic.composeapp.generated.resources.automix_ov_queue_stopped
import simpmusic.composeapp.generated.resources.automix_ov_queue_too_long
import simpmusic.composeapp.generated.resources.automix_ov_queue_waiting
import simpmusic.composeapp.generated.resources.automix_ov_sort_changed
import simpmusic.composeapp.generated.resources.automix_ov_sort_mixing
import simpmusic.composeapp.generated.resources.automix_ov_sorted
import simpmusic.composeapp.generated.resources.automix_ov_sorted_already
import simpmusic.composeapp.generated.resources.automix_ov_sorted_saved
import simpmusic.composeapp.generated.resources.automix_ov_stage_finding
import simpmusic.composeapp.generated.resources.automix_ov_stage_loading
import simpmusic.composeapp.generated.resources.automix_ov_stage_measuring
import simpmusic.composeapp.generated.resources.automix_ov_stage_saving
import simpmusic.composeapp.generated.resources.automix_ov_stage_waiting
import simpmusic.composeapp.generated.resources.automix_ov_stays
import simpmusic.composeapp.generated.resources.automix_ov_too_long_next
import simpmusic.composeapp.generated.resources.automix_ov_too_long_this
import simpmusic.composeapp.generated.resources.automix_ov_too_many_points
import simpmusic.composeapp.generated.resources.automix_ov_unknown
import simpmusic.composeapp.generated.resources.automix_ov_unreadable
import simpmusic.composeapp.generated.resources.automix_ov_window_heard
import simpmusic.composeapp.generated.resources.automix_ov_window_loop
import simpmusic.composeapp.generated.resources.automix_ov_window_none
import simpmusic.composeapp.generated.resources.automix_ov_window_waits
import simpmusic.composeapp.generated.resources.best_mix_too_few
import simpmusic.composeapp.generated.resources.transition_bars
import simpmusic.composeapp.generated.resources.transition_bpm
import simpmusic.composeapp.generated.resources.transition_bpm_change
import simpmusic.composeapp.generated.resources.transition_no_loop
import simpmusic.composeapp.generated.resources.transition_seconds

/* What the Automix overview says about a mix in words. */

/** Mixes off the beat: they have no tempo to tell but a reason. */
private val offBeat = setOf("fade", "handover", "bridge")

/** "Blend · 8 bars · 120 → 124 BPM · 16.0 s". A loop mix always tells both tempos. */
internal fun headline(picture: TransitionPicture): Said {
    val from = picture.fromBpm.roundToInt()
    val to = picture.toBpm.roundToInt()
    val parts = mutableListOf(transitionKinds.said(picture.kind))
    if (picture.bars > 0) parts += say(Res.string.transition_bars, picture.bars)
    if (from > 0 && to > 0 && picture.kind !in offBeat) {
        parts += if (from == to && picture.kind != "loop") say(Res.string.transition_bpm, from) else say(Res.string.transition_bpm_change, from, to)
    }
    parts += long(picture)
    if (picture.kind in offBeat) picture.overview.reason?.let { parts += Said.Plain(it) }
    return parts.joined()
}

private fun long(picture: TransitionPicture) = say(Res.string.transition_seconds, tenths(picture.seconds))

/** What the pill on the window says: the bars, or the seconds of a mix that counts none. */
internal fun length(picture: TransitionPicture): Said {
    val bars = say(Res.string.transition_bars, picture.bars)
    return when {
        picture.bars == 0 -> long(picture)
        picture.length == 0 && picture.preset != "loop" -> say(Res.string.automix_ov_auto_is, bars)
        else -> bars
    }
}

internal fun tenths(sec: Double): String = (sec * 10).roundToLong().let { "${it / 10}.${it % 10}" }

/** "3:12". */
internal fun minutes(sec: Double): String = clock(sec.coerceAtLeast(0.0).roundToLong())

private fun clock(sec: Long) = "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"

/** "3:12.4", or "3:12.440". */
internal fun place(sec: Double, toTheMs: Boolean = false): String {
    val parts = if (toTheMs) 1000 else 10
    val all = (sec.coerceAtLeast(0.0) * parts).roundToLong()
    return clock(all / parts) + "." + (all % parts).toString().padStart(if (toTheMs) 3 else 1, '0')
}

/** A song on its way elsewhere under the finger, [by] seconds further on, and why it can't go further. */
internal data class Moving(val outgoing: Boolean, val by: Double, val held: MoveHeld?)

/** "3:12.4 (bar 81)", with the song [by] seconds further on. */
private fun spot(sec: Double, side: TransitionOverview.Side, by: Double, toTheMs: Boolean): Said {
    val at = place(sec + by, toTheMs)
    val bar =
        if (by != 0.0 && side.barSec > 0) {
            // Counted from the song's first bar: where it was may be any beat of its bar.
            floor((sec + by - side.firstBar) / side.barSec + 1e-3).toInt() + 1
        } else {
            side.bar
        }
    return if (bar == null) Said.Plain(at) else say(Res.string.automix_ov_at_bar, at, bar.coerceAtLeast(1))
}

/** Where both songs meet, while one of them may be on its way elsewhere. */
internal fun places(picture: TransitionPicture, moving: Moving? = null, toTheMs: Boolean = false): Said {
    fun by(outgoing: Boolean) = moving?.takeIf { it.outgoing == outgoing }?.by ?: 0.0
    val overview = picture.overview
    var said =
        say(
            Res.string.automix_ov_places,
            spot(picture.fromSec, overview.from, by(true), toTheMs),
            spot(picture.toSec, overview.to, by(false), toTheMs),
        )
    if (overview.to.lateSec > 0) said = listOf(said, say(Res.string.automix_ov_late_by, tenths(overview.to.lateSec))).joined(", ")
    val held = moving?.held ?: return said
    return listOf(said, say(Res.string.automix_ov_held, why(held))).joined()
}

private fun why(held: MoveHeld): Said =
    say(
        when (held) {
            MoveHeld.PLAYED_ALREADY -> Res.string.automix_ov_held_played
            MoveHeld.ENDS_BEFORE_FIRST -> Res.string.automix_ov_held_first_ends
            MoveHeld.STARTS_THERE -> Res.string.automix_ov_held_starts
            MoveHeld.ENDS_BEFORE_NEXT -> Res.string.automix_ov_held_next_ends
            MoveHeld.NUDGED_ENOUGH -> Res.string.automix_ov_held_nudges
        },
    )

/** Why a song stays where it is. */
internal fun held(held: MoveHeld): Said = if (held == MoveHeld.NUDGED_ENOUGH) why(held) else say(Res.string.automix_ov_stays, why(held))

/** After a nudge: where the songs are to the millisecond, or 10 ms wouldn't show, and what was moved again. */
internal fun nudged(picture: TransitionPicture): Said =
    (listOf(places(picture, toTheMs = true)) + picture.overview.warnings.map { Said.Plain("⚠ $it") }).joined()

/** "Mix in 0:42", and during the mix how much of it was heard. */
internal fun mixClock(at: Double?, picture: TransitionPicture, paused: Boolean): Said? {
    if (at == null || at > picture.seconds) return null
    val said =
        if (at < 0) say(Res.string.automix_ov_mix_in, minutes(-at)) else say(Res.string.automix_ov_mixing, minutes(at), minutes(picture.seconds))
    return if (paused) say(Res.string.automix_ov_paused, said) else said
}

/** A line of the progress row. [done]: from 0 to 1; null without a bar, or for one that says no more than that it [goesOn]. */
internal class Doing(val said: Said, val done: Float? = null, val goesOn: Boolean = false, val failed: Boolean = false)

/** How far the analysis of the two songs is; [ofNext]: of the second one. */
internal fun analysing(of: AnalysisProgress, ofNext: Boolean): Doing {
    val stage =
        when (of.stage) {
            AnalysisProgress.Stage.WAITING -> Res.string.automix_ov_stage_waiting
            AnalysisProgress.Stage.LOADING -> Res.string.automix_ov_stage_loading
            AnalysisProgress.Stage.MEASURING -> Res.string.automix_ov_stage_measuring
            AnalysisProgress.Stage.FINDING -> Res.string.automix_ov_stage_finding
            AnalysisProgress.Stage.SAVING -> Res.string.automix_ov_stage_saving
            AnalysisProgress.Stage.FAILED -> {
                val why = of.reason?.let { Said.Plain(it) } ?: say(Res.string.automix_ov_unknown)
                return Doing(say(if (ofNext) Res.string.automix_ov_failed_next else Res.string.automix_ov_failed_this, why), failed = true)
            }
            AnalysisProgress.Stage.TOO_LONG ->
                return Doing(say(if (ofNext) Res.string.automix_ov_too_long_next else Res.string.automix_ov_too_long_this))
        }
    val text = if (ofNext) Res.string.automix_ov_analysing_next else Res.string.automix_ov_analysing_this
    return Doing(say(text, say(stage), of.stage.percent), done = of.stage.percent / 100f)
}

/** What is being done about an addon's copy of the playing song. */
internal fun copying(of: ComingCopy): Doing {
    val copy = say(if (of.lossless) Res.string.automix_ov_copy_lossless else Res.string.automix_ov_copy_addon)
    val said =
        when (of.step) {
            ComingCopy.Step.ASKING -> say(Res.string.automix_ov_addons)
            ComingCopy.Step.GETTING -> say(Res.string.automix_ov_copy_getting, copy)
            ComingCopy.Step.FITTING -> say(Res.string.automix_ov_copy_fitting, copy)
            ComingCopy.Step.SWITCHING -> say(Res.string.automix_ov_copy_switching, copy)
            ComingCopy.Step.READY -> say(if (of.lossless) Res.string.automix_ov_copy_ready_lossless else Res.string.automix_ov_copy_ready_addon)
        }
    return Doing(said, goesOn = of.step != ComingCopy.Step.READY)
}

/** What Best Mix did. */
internal fun sorted(of: BestMixResult): Said =
    when (of.state) {
        BestMixResult.State.SORTED ->
            if (of.saved > 0) say(Res.string.automix_ov_sorted_saved, of.sorted, of.saved, of.checked, of.onTheBeat)
            else say(Res.string.automix_ov_sorted, of.sorted, of.checked, of.onTheBeat)
        BestMixResult.State.ALREADY_BEST -> say(Res.string.automix_ov_sorted_already)
        BestMixResult.State.TOO_FEW -> say(Res.string.best_mix_too_few)
        BestMixResult.State.MIXING -> say(Res.string.automix_ov_sort_mixing)
        BestMixResult.State.QUEUE_CHANGED -> say(Res.string.automix_ov_sort_changed)
    }

/** How far the analysis of the queue is, or how it ended. Null before the first one. */
internal fun analysed(of: QueueAnalysis): Said? {
    val first =
        when {
            of.state == QueueAnalysis.State.IDLE -> return null
            of.all == 0 -> return say(Res.string.automix_ov_queue_reading)
            of.state == QueueAnalysis.State.RUNNING -> Res.string.automix_ov_queue_done
            of.state == QueueAnalysis.State.FINISHED -> Res.string.automix_ov_queue_finished
            else -> Res.string.automix_ov_queue_stopped
        }
    val parts = mutableListOf(say(first, of.done, of.all))
    if (of.before > 0) parts += say(Res.string.automix_ov_queue_before, of.before)
    if (of.now > 0) parts += say(Res.string.automix_ov_queue_now, of.now)
    if (of.tooLong > 0) parts += say(Res.string.automix_ov_queue_too_long, of.tooLong)
    if (of.failed > 0) parts += say(Res.string.automix_ov_queue_failed, of.failed)
    if (of.waiting && of.state == QueueAnalysis.State.RUNNING) parts += say(Res.string.automix_ov_queue_waiting)
    if (of.all >= of.most) parts += say(Res.string.automix_ov_queue_most, of.most)
    return parts.joined()
}

/** Why the songs can't be moved in this mix. */
internal fun windowOff(picture: TransitionPicture, heard: Boolean): Said? =
    when {
        heard -> say(Res.string.automix_ov_window_heard)
        picture.kind == "loop" -> say(Res.string.automix_ov_window_loop)
        picture.preset == "loop" -> noLoop(picture)
        picture.preset == "none" -> say(Res.string.automix_ov_window_none)
        !picture.overview.analysed -> say(Res.string.automix_ov_window_waits)
        else -> null
    }

/** Why another mix plays than the loop that was picked. */
private fun noLoop(picture: TransitionPicture): Said =
    picture.overview.noLoop?.let { say(Res.string.automix_ov_no_loop, it) } ?: say(Res.string.transition_no_loop)

/** The one thing to know about the mix as it stands, the most pressing first. */
internal fun note(picture: TransitionPicture, edited: Boolean, heard: Boolean): Said {
    val overview = picture.overview
    val loop = picture.kind == "loop"
    val reason = overview.reason?.takeIf { picture.kind !in offBeat } // the headline has it already
    return when {
        heard -> say(Res.string.automix_ov_live)
        picture.preset == "loop" && !loop -> noLoop(picture)
        overview.warnings.isNotEmpty() -> overview.warnings.map { Said.Plain(it) }.joined()
        picture.length > 0 && picture.bars > 0 && picture.bars != picture.length && !loop ->
            say(Res.string.automix_ov_fewer_bars, picture.length, picture.bars)
        !loop && (overview.placed || overview.to.lateSec > 0) -> places(picture)
        picture.locked -> say(Res.string.automix_ov_is_locked)
        edited -> say(Res.string.automix_ov_is_kept)
        reason != null -> Said.Plain(reason)
        else -> windowOff(picture, heard = false) ?: say(Res.string.automix_ov_drag_touch)
    }
}

/** Why there is no picture of the mix. [answered]: false until the player was asked. */
internal fun nothing(answered: Boolean, overview: MixOverview?): Said {
    overview?.fault?.let { return say(Res.string.automix_ov_fault, it) }
    val text =
        when {
            !answered -> Res.string.automix_ov_planning
            overview == null -> Res.string.automix_ov_nothing_plays
            overview.to == null -> Res.string.automix_ov_nothing_next
            else ->
                when (overview.progress?.stage) {
                    null -> Res.string.automix_ov_planning
                    AnalysisProgress.Stage.FAILED, AnalysisProgress.Stage.TOO_LONG -> Res.string.automix_ov_plain
                    else -> Res.string.automix_ov_planned_later
                }
        }
    return say(text)
}

internal fun refusal(why: DrawingRefusal): Said =
    say(
        when (why) {
            DrawingRefusal.TOO_MANY_POINTS -> Res.string.automix_ov_too_many_points
            DrawingRefusal.LAST_POINT -> Res.string.automix_ov_last_point
        },
    )

/** Why what the user changes isn't kept. */
internal fun unsaved(why: MixesUnsaved): Said =
    say(
        when (why) {
            MixesUnsaved.UNREADABLE -> Res.string.automix_ov_unreadable
            MixesUnsaved.NOT_WRITTEN -> Res.string.automix_ov_not_written
        },
    )

/** What an imported file did, in a line. [replaced]: the saved mixes that differ were replaced by its own. */
internal fun became(file: MixImport, replaced: Boolean): Said {
    file.refused?.let { return Said.Plain(it) }
    val differ = file.changes.size
    val parts = mutableListOf(say(Res.string.automix_ov_imported, file.new + if (replaced) differ else 0))
    if (file.same > 0) parts += say(Res.string.automix_ov_already_saved, file.same)
    if (differ > 0 && !replaced) parts += say(Res.string.automix_ov_kept_mine, differ)
    parts += file.notes.map { Said.Plain(it) }
    return parts.joined()
}

/** A file named after two songs: only the letters and digits of their titles. */
internal fun pairFile(from: String, to: String): String = "${slug(from)}-${slug(to)}.json"

private fun slug(title: String) = title.lowercase().filter { it.isLetterOrDigit() }.take(24).ifEmpty { "song" }

/** How many lanes drawn by hand [change] would replace. */
internal fun drawingsReplaced(picture: TransitionPicture, change: TransitionChange): Int {
    val lanes = picture.overview.lines.filter { it.byHand }.map { it.lane }.distinct()
    return when (change) {
        is TransitionChange.Preset -> if (change.name == "custom") 0 else lanes.size
        is TransitionChange.Shape -> lanes.count { it == change.lane }
        is TransitionChange.Bars, is TransitionChange.BeatMatch, TransitionChange.Unplace -> if (picture.overview.buildUp) lanes.size else 0
        else -> 0
    }
}
