/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What the Automix overview says about a mix in words.

use super::names;
use crate::{
    components::fork::{mix::Pull, mix_parts::minutes},
    models::fork::{
        addons::{Coming, CopyStep},
        mix::{
            Analysis, AnalysisState, Deck, Held, Outlook, Picture, Progress, Refusal, Sorted,
            Sorting, Stage, Unsaved,
        },
    },
    t,
};

/// "Blend · 8 bars · 120 → 124 BPM · 16.0 s". A mix off the beat has no tempo to tell but a reason, and a loop mix always tells
/// both.
pub(super) fn headline(picture: &Picture) -> String {
    let (from, to) = (
        picture.from_bpm.round() as i64,
        picture.to_bpm.round() as i64,
    );
    let mut parts = vec![names::kind(&picture.kind).to_owned()];
    if picture.bars > 0 {
        parts.push(t!(transition_bars, picture.bars));
    }
    let off_beat = matches!(&*picture.kind, "fade" | "handover" | "bridge");
    if from > 0 && to > 0 && !off_beat {
        parts.push(if from == to && picture.kind != "loop" {
            t!(transition_bpm, from)
        } else {
            t!(transition_bpm_change, from, to)
        });
    }
    parts.push(long(picture));
    if off_beat {
        parts.extend(picture.reason.clone());
    }
    parts.join(" · ")
}

/// "16.0 s".
fn long(picture: &Picture) -> String {
    t!(transition_seconds, format!("{:.1}", picture.seconds))
}

/// What the pill on the window says: the bars, or the seconds of a mix that counts none.
pub(super) fn length(picture: &Picture) -> String {
    let bars = t!(transition_bars, picture.bars);
    match (picture.bars, picture.length) {
        (0, _) => long(picture),
        (_, 0) if picture.preset != "loop" => t!(automix_ov_auto_is, bars),
        _ => bars,
    }
}

/// "3:12.4".
fn place(seconds: f64) -> String {
    let all = (seconds.max(0.) * 10.).round() as u64;
    format!("{}:{:02}.{}", all / 600, all / 10 % 60, all % 10)
}

/// "3:12.440".
fn exact(seconds: f64) -> String {
    let all = (seconds.max(0.) * 1000.).round() as u64;
    let (minutes, seconds) = (all / 60_000, all / 1000 % 60);
    format!("{minutes}:{seconds:02}.{:03}", all % 1000)
}

/// "3:12.4 (bar 81)", with the song `by` seconds further on.
fn spot(second: f64, deck: &Deck, by: f64, to_the_ms: bool) -> String {
    let at = if to_the_ms {
        exact(second + by)
    } else {
        place(second + by)
    };
    let bar = if by != 0. && deck.bar_sec > 0. {
        // Counted from the song's first bar: where it was may be any beat of its bar.
        let bars = (second + by - deck.first_bar) / deck.bar_sec;
        Some((bars + 1e-3).floor() as i32 + 1)
    } else {
        deck.bar
    };
    bar.map_or(at.clone(), |bar| t!(automix_ov_at_bar, at, bar.max(1)))
}

/// Where both songs meet, while one of them may be on its way elsewhere.
pub(super) fn places(picture: &Picture, pull: Option<Pull>, to_the_ms: bool) -> String {
    let by = |outgoing: bool| {
        pull.filter(|pull| pull.outgoing == outgoing)
            .map_or(0., |pull| pull.by)
    };
    let mut said = t!(
        automix_ov_places,
        spot(picture.from_sec, &picture.from, by(true), to_the_ms),
        spot(picture.to_sec, &picture.to, by(false), to_the_ms)
    );
    if picture.to.late_sec > 0. {
        let late = format!("{:.1}", picture.to.late_sec);
        said = format!("{said}, {}", t!(automix_ov_late_by, late));
    }
    if let Some(why) = pull.and_then(|pull| pull.held) {
        said = format!("{said} · {}", t!(automix_ov_held, reason(why)));
    }
    said
}

fn reason(why: Held) -> &'static str {
    match why {
        Held::PlayedAlready => t!(automix_ov_held_played),
        Held::EndsBeforeFirst => t!(automix_ov_held_first_ends),
        Held::StartsThere => t!(automix_ov_held_starts),
        Held::EndsBeforeNext => t!(automix_ov_held_next_ends),
        Held::NudgedEnough => t!(automix_ov_held_nudges),
    }
}

/// Why a song stays where it is.
pub(super) fn held(why: Held) -> String {
    if why == Held::NudgedEnough {
        reason(why).to_owned()
    } else {
        t!(automix_ov_stays, reason(why))
    }
}

/// After a nudge: where the songs are to the millisecond, or 10 ms wouldn't show, and what was moved again.
pub(super) fn nudged(picture: &Picture) -> String {
    let mut parts = vec![places(picture, None, true)];
    parts.extend(picture.warnings.iter().map(|it| format!("⚠ {it}")));
    parts.join(" · ")
}

/// "Mix in 0:42", and during the mix how much of it was heard.
pub(super) fn clock(at: Option<f64>, picture: &Picture, paused: bool) -> Option<String> {
    let at = at?;
    let said = if at < 0. {
        t!(automix_ov_mix_in, minutes(-at))
    } else if at <= picture.seconds {
        t!(automix_ov_mixing, minutes(at), minutes(picture.seconds))
    } else {
        return None;
    };
    Some(if paused {
        t!(automix_ov_paused, said)
    } else {
        said
    })
}

/// What is to be said of the analysis of the two songs, and how far it is: None when there is no telling.
pub(super) fn progress(of: &Progress) -> (String, Option<f32>) {
    let stage = match of.stage {
        Stage::Waiting => t!(automix_ov_stage_waiting),
        Stage::Loading => t!(automix_ov_stage_loading),
        Stage::Measuring => t!(automix_ov_stage_measuring),
        Stage::Finding => t!(automix_ov_stage_finding),
        Stage::Saving => t!(automix_ov_stage_saving),
        Stage::Failed => {
            let why = of.reason.as_deref().unwrap_or(t!(automix_ov_unknown));
            let said = if of.of_next {
                t!(automix_ov_failed_next, why)
            } else {
                t!(automix_ov_failed_this, why)
            };
            return (said, None);
        }
        Stage::TooLong => {
            let said = if of.of_next {
                t!(automix_ov_too_long_next)
            } else {
                t!(automix_ov_too_long_this)
            };
            return (said.to_owned(), None);
        }
    };
    let said = if of.of_next {
        t!(automix_ov_analysing_next, stage, of.percent)
    } else {
        t!(automix_ov_analysing_this, stage, of.percent)
    };
    (said, Some(of.percent as f32 / 100.))
}

/// What is being done about an add-on's copy of the playing song, and whether that goes on.
pub(super) fn copy(of: Coming) -> (String, bool) {
    let copy = if of.lossless {
        t!(automix_ov_copy_lossless)
    } else {
        t!(automix_ov_copy_addon)
    };
    let said = match of.step {
        CopyStep::Asking => t!(automix_ov_addons).to_owned(),
        CopyStep::Getting => t!(automix_ov_copy_getting, copy),
        CopyStep::Fitting => t!(automix_ov_copy_fitting, copy),
        CopyStep::Switching => t!(automix_ov_copy_switching, copy),
        CopyStep::Ready if of.lossless => t!(automix_ov_copy_ready_lossless).to_owned(),
        CopyStep::Ready => t!(automix_ov_copy_ready_addon).to_owned(),
    };
    (said, of.step != CopyStep::Ready)
}

/// What Best Mix did.
pub(super) fn sorted(of: &Sorted) -> String {
    match of.state {
        Sorting::Sorted if of.saved > 0 => {
            t!(
                automix_ov_sorted_saved,
                of.sorted,
                of.saved,
                of.checked,
                of.on_the_beat
            )
        }
        Sorting::Sorted => t!(automix_ov_sorted, of.sorted, of.checked, of.on_the_beat),
        Sorting::AlreadyBest => t!(automix_ov_sorted_already).to_owned(),
        Sorting::TooFew => t!(best_mix_too_few).to_owned(),
        Sorting::Mixing => t!(automix_ov_sort_mixing).to_owned(),
        Sorting::QueueChanged => t!(automix_ov_sort_changed).to_owned(),
    }
}

/// How far the analysis of the queue is, or how it ended. None before the first one.
pub(super) fn analysed(of: &Analysis) -> Option<String> {
    let done = of.before + of.now + of.failed + of.too_long;
    let said = match of.state {
        AnalysisState::Idle => return None,
        _ if of.all == 0 => return Some(t!(automix_ov_queue_reading).to_owned()),
        AnalysisState::Running => t!(automix_ov_queue_done, done, of.all),
        AnalysisState::Finished => t!(automix_ov_queue_finished, done, of.all),
        AnalysisState::Stopped => t!(automix_ov_queue_stopped, done, of.all),
    };
    let mut parts = vec![said];
    if of.before > 0 {
        parts.push(t!(automix_ov_queue_before, of.before));
    }
    if of.now > 0 {
        parts.push(t!(automix_ov_queue_now, of.now));
    }
    if of.too_long > 0 {
        parts.push(t!(automix_ov_queue_too_long, of.too_long));
    }
    if of.failed > 0 {
        parts.push(t!(automix_ov_queue_failed, of.failed));
    }
    if of.waiting && of.state == AnalysisState::Running {
        parts.push(t!(automix_ov_queue_waiting).to_owned());
    }
    if of.all >= of.most {
        parts.push(t!(automix_ov_queue_most, of.most));
    }
    Some(parts.join(" · "))
}

/// Why the songs can't be moved in this mix.
pub(super) fn window_off(picture: &Picture, heard: bool) -> Option<String> {
    let why = if heard {
        t!(automix_ov_window_heard)
    } else if picture.kind == "loop" {
        t!(automix_ov_window_loop)
    } else if picture.preset == "loop" {
        return Some(no_loop(picture));
    } else if picture.preset == "none" {
        t!(automix_ov_window_none)
    } else if !picture.is_analysed {
        t!(automix_ov_window_waits)
    } else {
        return None;
    };
    Some(why.to_owned())
}

/// Why another mix plays than the loop that was picked.
fn no_loop(picture: &Picture) -> String {
    picture.no_loop.as_ref().map_or_else(
        || t!(transition_no_loop).to_owned(),
        |why| t!(automix_ov_no_loop, why),
    )
}

/// The one thing to know about the mix as it stands, the most pressing first.
pub(super) fn note(picture: &Picture, edited: bool, heard: bool) -> String {
    if heard {
        return t!(automix_ov_live).to_owned();
    }
    if picture.preset == "loop" && picture.kind != "loop" {
        return no_loop(picture);
    }
    if !picture.warnings.is_empty() {
        return picture.warnings.join(" · ");
    }
    if picture.length > 0
        && picture.bars > 0
        && picture.bars != picture.length
        && picture.kind != "loop"
    {
        return t!(automix_ov_fewer_bars, picture.length, picture.bars);
    }
    if picture.kind != "loop" && (picture.is_placed || picture.to.late_sec > 0.) {
        return places(picture, None, false);
    }
    if picture.is_locked {
        return t!(automix_ov_is_locked).to_owned();
    }
    if edited {
        return t!(automix_ov_is_kept).to_owned();
    }
    // A mix off the beat says so above already.
    let off_beat = matches!(&*picture.kind, "fade" | "handover" | "bridge");
    let reason = picture.reason.clone().filter(|_| !off_beat);
    reason.unwrap_or_else(|| {
        window_off(picture, heard).unwrap_or_else(|| t!(automix_ov_drag).to_owned())
    })
}

/// What the button in the player's capsule says of the next mix.
pub(super) fn outlook(of: Outlook) -> &'static str {
    match of {
        Outlook::NothingPlays => t!(automix_ov_tip_idle),
        Outlook::NothingNext => t!(automix_ov_tip_nothing_next),
        Outlook::NotAnalysed => t!(automix_ov_tip_not_analysed),
        Outlook::Planned => t!(automix_ov_tip_planned),
        Outlook::Mixing => t!(automix_ov_tip_mixing),
    }
}

pub(super) fn refusal(why: Refusal) -> &'static str {
    match why {
        Refusal::TooManyPoints => t!(automix_ov_too_many_points),
        Refusal::LastPoint => t!(automix_ov_last_point),
    }
}

/// Why what the user changes isn't kept.
pub(super) fn unsaved(why: Unsaved) -> &'static str {
    match why {
        Unsaved::Unreadable => t!(automix_ov_unreadable),
        Unsaved::NotWritten => t!(automix_ov_not_written),
    }
}

#[cfg(test)]
mod tests {
    use super::{analysed, exact, headline, note, nudged, place, places, window_off};
    use crate::{
        components::fork::mix::{Pull, tests::picture},
        models::fork::mix::{Analysis, AnalysisState},
    };

    #[test]
    fn a_place_in_a_song_is_told_to_the_tenth_or_the_millisecond() {
        assert_eq!(place(192.44), "3:12.4");
        assert_eq!(place(59.96), "1:00.0");
        assert_eq!(place(-1.), "0:00.0");
        assert_eq!(exact(192.44), "3:12.440");
        assert_eq!(exact(59.9996), "1:00.000");
    }

    #[test]
    fn a_nudge_can_be_seen() {
        let mut moved = picture();
        let before = nudged(&moved);
        moved.from_sec += 0.01;
        assert_ne!(before, nudged(&moved));
    }

    #[test]
    fn one_note_at_a_time_and_the_most_pressing_first() {
        let mut picture = picture();
        picture.reason = Some("why".into());
        assert_eq!(note(&picture, false, false), "why");
        let kept = note(&picture, true, false);
        assert_ne!(kept, "why");
        picture.warnings = vec!["too short".into()];
        assert_eq!(note(&picture, true, false), "too short");
        assert_ne!(note(&picture, true, true), "too short");
        picture.preset = "loop".into();
        picture.no_loop = Some("singing".into());
        assert!(note(&picture, true, false).contains("singing"));
        picture.kind = "fade".into();
        assert!(headline(&picture).ends_with("why"));
    }

    #[test]
    fn a_mix_off_the_beat_tells_no_tempo_and_a_loop_both() {
        let mut picture = picture();
        assert_eq!(headline(&picture).matches("120").count(), 1);
        picture.kind = "loop".into();
        assert_eq!(headline(&picture).matches("120").count(), 2);
        for kind in ["fade", "handover", "bridge"] {
            picture.kind = kind.into();
            picture.reason = Some("too far apart".into());
            let said = headline(&picture);
            assert!(!said.contains("120") && said.contains("too far apart"));
        }
    }

    #[test]
    fn a_dragged_song_counts_its_bars_from_its_first() {
        let mut picture = picture();
        // The fourth beat of bar 51, whose next beat is in bar 52.
        (picture.from_sec, picture.from.bar) = (101.5, Some(51));
        let by = |by: f64| {
            let pull = Pull {
                outgoing: true,
                by,
                seen: by,
                held: None,
                free: false,
            };
            places(&picture, Some(pull), false)
        };
        assert!(by(0.5).contains("52"), "{}", by(0.5));
        assert!(by(-0.5).contains("51"));
        picture.from.bar = None;
        assert!(!places(&picture, None, false).contains("51"));
    }

    #[test]
    fn a_song_can_be_moved_only_where_the_mix_has_a_window() {
        let mut picture = picture();
        assert_eq!(window_off(&picture, false), None);
        assert!(window_off(&picture, true).is_some());
        picture.is_analysed = false;
        assert!(window_off(&picture, false).is_some());
        picture.is_analysed = true;
        picture.preset = "none".into();
        assert!(window_off(&picture, false).is_some());
        picture.preset = "loop".into();
        picture.no_loop = Some("singing".into());
        assert!(window_off(&picture, false).unwrap().contains("singing"));
    }

    #[test]
    fn the_queue_says_what_was_there_before() {
        let mut of = Analysis {
            state: AnalysisState::Idle,
            before: 3,
            now: 2,
            failed: 0,
            too_long: 1,
            all: 12,
            most: 200,
            waiting: false,
        };
        assert_eq!(analysed(&of), None);
        of.state = AnalysisState::Running;
        let running = analysed(&of).unwrap();
        assert_eq!(running.matches(" · ").count(), 3, "{running}");
        assert!(running.contains('6'), "all that were checked: {running}");
        of.waiting = true;
        assert_eq!(analysed(&of).unwrap().matches(" · ").count(), 4);
        of.waiting = false;
        of.state = AnalysisState::Finished;
        assert_ne!(analysed(&of).unwrap(), running);
        of.all = 200;
        assert!(analysed(&of).unwrap().contains("200"));
    }
}
