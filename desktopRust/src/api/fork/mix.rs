/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use crate::{
    api::{Client, Lines, Request},
    models::fork::mix::{Exported, Import, Moved, Preview, Queue, Sorted, Transition, Upcoming},
};
use serde_json::json;

pub fn queue(client: &Client) -> Request<Queue> {
    client.get("/fork/mix/queue", &[])
}

/// Puts the coming songs in the order that mixes best.
pub fn best(client: &Client) -> Request<Sorted> {
    client.patient().post_for("/fork/mix/best", &json!({}))
}

pub fn restore_order(client: &Client) -> Request<()> {
    client.patient().post("/fork/mix/best/restore", &json!({}))
}

/// How the song `ahead` places after the playing one goes into the next.
pub fn transition(client: &Client, ahead: usize) -> Request<Upcoming> {
    client.get("/fork/mix/transition", &[("ahead", &ahead.to_string())])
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
    Lock(bool),
    Reset,
}

pub fn change(client: &Client, of: &Transition, change: Change) -> Request<()> {
    let (part, value, lane) = match change {
        Change::Preset(name) => ("PRESET", name, None),
        Change::Bars(bars) => ("BARS", bars.to_string(), None),
        Change::BeatMatch(name) => ("BEAT_MATCH", name, None),
        Change::Shape(lane, name) => ("SHAPE", name, Some(lane)),
        Change::Lock(on) => ("LOCK", on.to_string(), None),
        Change::Reset => ("RESET", String::new(), None),
    };
    client.post(
        "/fork/mix/transition/change",
        &json!({ "from": of.from, "to": of.to, "part": part, "value": value, "lane": lane }),
    )
}

/// Where one of the two songs goes to: `by` seconds further on, on a bar line unless it is `exact`.
#[derive(Clone, Copy)]
pub struct Move {
    pub outgoing: bool,
    pub by: f64,
    pub exact: bool,
}

pub fn move_song(client: &Client, of: &Transition, ahead: usize, to: Move) -> Request<Moved> {
    client.post_for(
        "/fork/mix/transition/move",
        &json!({
            "from": of.from,
            "to": of.to,
            "ahead": ahead,
            "outgoing": to.outgoing,
            "bySec": to.by,
            "exact": to.exact,
        }),
    )
}

/// Plays the transition by itself until it ends or what this returns is dropped.
pub fn preview(client: &Client, of: &Transition) -> Lines<Preview> {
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

pub fn export(client: &Client, path: &str) -> Request<Exported> {
    client
        .patient()
        .post_for("/fork/mix/files/export", &json!({ "path": path }))
}
