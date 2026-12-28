/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use crate::{
    api::{Client, Lines, Request},
    models::fork::mix::{
        Done, Drawn, Exported, Import, Moved, Point, Preview, Queue, Sorted, Transition, Upcoming,
    },
};
use serde::Serialize;
use serde_json::json;

pub fn queue(client: &Client) -> Request<Queue> {
    client.get("/fork/mix/queue", &[])
}

/// Puts the coming songs in the order that mixes best.
pub fn best(client: &Client) -> Request<Sorted> {
    client.patient().post_for("/fork/mix/best", &json!({}))
}

pub fn restore_order(client: &Client) -> Request<Done> {
    client
        .patient()
        .post_for("/fork/mix/best/restore", &json!({}))
}

/// The overview was opened or closed: what only it needs may come or go.
pub fn shown(client: &Client, on: bool) -> Request<()> {
    client.post("/fork/mix/shown", &json!({ "on": on }))
}

/// Has all coming songs analysed, or only the next few again.
pub fn analyse_queue(client: &Client, on: bool) -> Request<()> {
    client.post("/fork/mix/queue/analyse", &json!({ "on": on }))
}

/// The pair `by` places after `of`, which was `steps` after the first one; the first is that of the mix that is heard, or
/// else the playing song's, and is given too when `of` is gone.
pub fn transition(
    client: &Client,
    of: Option<&Pair>,
    steps: usize,
    by: isize,
) -> Request<Upcoming> {
    let (steps, by) = (steps.to_string(), by.to_string());
    let mut asked = vec![("steps", &*steps), ("by", &*by)];
    if let Some(of) = of {
        asked.extend([("from", &*of.from), ("to", &*of.to)]);
    }
    client.get("/fork/mix/transition", &asked)
}

/// Plays the playing song on from shortly before its mix with the next one.
pub fn hear(client: &Client, of: &Pair) -> Request<Done> {
    client.patient().post_for(
        "/fork/mix/transition/hear",
        &json!({ "from": of.from, "to": of.to }),
    )
}

/// What the user may set. The names are the mix file's own.
#[derive(Clone, Debug, PartialEq)]
pub enum Change {
    Preset(String),
    /// 0: as long as fits best.
    Bars(u32),
    BeatMatch(String),
    /// One curve of the transition, and the shape it gets.
    Shape(String, String),
    /// The next song comes in so many seconds after the mix's start.
    Late(f64),
    /// Automix chooses where the songs meet.
    Unplace,
    Lock(bool),
    Reset,
}

/// The ids of two songs, the first one going into the second.
#[derive(Clone, Debug, PartialEq)]
pub struct Pair {
    pub from: String,
    pub to: String,
}

impl Pair {
    pub fn of(transition: &Transition) -> Option<Self> {
        Some(Self {
            from: transition.from.id.clone(),
            to: transition.to.as_ref()?.id.clone(),
        })
    }
}

/// A step of drawing a curve by hand.
#[derive(Clone, Debug, PartialEq)]
pub enum Draw {
    /// Makes a lane's curves points.
    Start(String),
    /// The whole curve of one song anew.
    Line {
        curve: String,
        outgoing: bool,
        points: Vec<Point>,
    },
    Delete {
        curve: String,
        outgoing: bool,
        index: usize,
    },
    Repeat {
        curve: String,
        from: f64,
        length: f64,
    },
    Undo,
}

pub fn draw(client: &Client, of: &Pair, step: Draw) -> Request<Drawn> {
    let (mut on, mut outgoing, mut index) = (None, false, None);
    let (mut points, mut start, mut length) = (None, None, None);
    let step = match step {
        Draw::Start(lane) => {
            on = Some(lane);
            "START"
        }
        Draw::Line {
            curve,
            outgoing: first,
            points: all,
        } => {
            (on, outgoing, points) = (Some(curve), first, Some(all));
            "LINE"
        }
        Draw::Delete {
            curve,
            outgoing: first,
            index: at,
        } => {
            (on, outgoing, index) = (Some(curve), first, Some(at));
            "DELETE"
        }
        Draw::Repeat {
            curve,
            from,
            length: long,
        } => {
            (on, start, length) = (Some(curve), Some(from), Some(long));
            "REPEAT"
        }
        Draw::Undo => "UNDO",
    };
    client.post_for(
        "/fork/mix/transition/draw",
        &json!({
            "from": of.from,
            "to": of.to,
            "step": step,
            "curve": on,
            "outgoing": outgoing,
            "index": index,
            "points": points,
            "start": start,
            "length": length,
        }),
    )
}

pub fn change(client: &Client, of: &Pair, change: Change) -> Request<()> {
    let (part, value, lane) = match change {
        Change::Preset(name) => ("PRESET", name, None),
        Change::Bars(bars) => ("BARS", bars.to_string(), None),
        Change::BeatMatch(name) => ("BEAT_MATCH", name, None),
        Change::Shape(lane, name) => ("SHAPE", name, Some(lane)),
        Change::Late(seconds) => ("LATE", seconds.to_string(), None),
        Change::Unplace => ("UNPLACE", String::new(), None),
        Change::Lock(on) => ("LOCK", on.to_string(), None),
        Change::Reset => ("RESET", String::new(), None),
    };
    client.post(
        "/fork/mix/transition/change",
        &json!({ "from": of.from, "to": of.to, "part": part, "value": value, "lane": lane }),
    )
}

#[derive(Clone, Copy, Debug, PartialEq, Serialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Step {
    /// To the nearest whole beat from where the song was.
    Beats,
    Free,
    /// 10 ms, whatever is asked for.
    Nudge,
}

/// Where one of the two songs goes to: `by` seconds further on.
#[derive(Clone, Copy)]
pub struct Move {
    pub outgoing: bool,
    pub by: f64,
    pub step: Step,
}

pub fn move_song(client: &Client, of: &Pair, to: Move) -> Request<Moved> {
    client.post_for(
        "/fork/mix/transition/move",
        &json!({
            "from": of.from,
            "to": of.to,
            "outgoing": to.outgoing,
            "bySec": to.by,
            "step": to.step,
        }),
    )
}

/// Plays the transition by itself until it ends or what this returns is dropped.
pub fn preview(client: &Client, of: &Pair) -> Lines<Preview> {
    client.lines(
        "/fork/mix/transition/preview",
        &[("from", &of.from), ("to", &of.to)],
    )
}

/// Reads a mix file. Its mixes are saved at once unless some would change what is saved.
pub fn import(client: &Client, path: &str) -> Request<Import> {
    client
        .patient()
        .post_for("/fork/mix/files/import", &json!({ "path": path }))
}

/// Saves the mixes of the file read last.
pub fn save(client: &Client, replace: bool) -> Request<Import> {
    client
        .patient()
        .post_for("/fork/mix/files/save", &json!({ "replace": replace }))
}

/// Plays the songs of the file read last. `name` is for a file without one.
pub fn play(client: &Client, name: &str) -> Request<()> {
    client.post("/fork/mix/files/play", &json!({ "name": name }))
}

/// Saves all mixes there, or only the one of `pair`.
pub fn export(client: &Client, path: &str, pair: Option<&Pair>) -> Request<Exported> {
    let (from, to) = pair.map(|pair| (&pair.from, &pair.to)).unzip();
    client.patient().post_for(
        "/fork/mix/files/export",
        &json!({ "path": path, "from": from, "to": to }),
    )
}
