/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, Debug, Default, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Queue {
    pub is_offered: bool,
    pub can_restore: bool,
    pub outlook: Outlook,
}

/// What comes next, as the button in the capsule tells it.
#[derive(Clone, Copy, Debug, Default, PartialEq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Outlook {
    #[default]
    NothingPlays,
    NothingNext,
    NotAnalysed,
    Planned,
    Mixing,
}

/// How Best Mix went.
#[derive(Clone, Copy, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Sorting {
    Sorted,
    AlreadyBest,
    TooFew,
    /// Refused: a mix is playing.
    Mixing,
    QueueChanged,
}

#[derive(Clone, Copy, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Sorted {
    pub state: Sorting,
    pub sorted: u32,
    /// The pairs that were planned for it.
    pub checked: u32,
    pub on_the_beat: u32,
    /// The neighbours with a saved mix.
    pub saved: u32,
}

#[derive(Debug, Deserialize)]
pub struct Done {
    /// False when it can't be now.
    pub done: bool,
}

#[derive(Debug, Deserialize)]
pub struct Upcoming {
    /// None: nothing plays.
    pub transition: Option<Transition>,
}

#[derive(Clone, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Transition {
    pub from: Song,
    /// None: nothing comes next.
    pub to: Option<Song>,
    /// The mix that is being heard, though the player already shows the song it goes into.
    pub is_heard: bool,
    /// How many seconds of it were heard when the server answered.
    pub heard_sec: Option<f64>,
    /// How many pairs lie before this one.
    pub steps: usize,
    pub is_last: bool,
    /// The user changed it; also known without a picture, as what can be undone is.
    pub is_edited: bool,
    pub can_undo: bool,
    /// None while one of the songs is not analysed.
    pub picture: Option<Picture>,
    /// Why the mix can't be planned.
    pub fault: Option<String>,
    pub progress: Option<Progress>,
    pub queue: Option<Analysis>,
    /// Why changes aren't kept.
    pub unsaved: Option<Unsaved>,
}

#[derive(Clone, Copy, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Unsaved {
    /// The saved mixes can't be read, and nothing is changed.
    Unreadable,
    /// A change plays, but only until the app closes.
    NotWritten,
}

#[derive(Clone, Debug, PartialEq, Deserialize)]
pub struct Song {
    pub id: String,
    pub title: String,
    pub artists: String,
    pub artwork: Option<String>,
    /// What is None is not known, or not yet.
    pub bpm: Option<f64>,
    pub camelot: Option<String>,
    pub key: Option<String>,
    pub seconds: Option<f64>,
}

#[derive(Clone, Copy, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Stage {
    Waiting,
    Loading,
    Measuring,
    Finding,
    Saving,
    Failed,
    TooLong,
}

/// How far the analysis of one of the two songs is.
#[derive(Clone, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Progress {
    pub stage: Stage,
    pub percent: u32,
    /// Why it failed.
    pub reason: Option<String>,
    pub of_next: bool,
}

#[derive(Clone, Copy, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum AnalysisState {
    Idle,
    Running,
    Finished,
    Stopped,
}

/// How far the analysis of the whole queue is, or how the last one ended.
#[derive(Clone, Copy, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Analysis {
    pub state: AnalysisState,
    /// Were analysed already, and are since.
    pub before: u32,
    pub now: u32,
    pub failed: u32,
    pub too_long: u32,
    /// 0 until the queue is read.
    pub all: u32,
    /// So many songs are analysed at most.
    pub most: u32,
    /// A mix is playing; it goes on after that.
    pub waiting: bool,
}

#[derive(Clone, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Picture {
    pub kind: String,
    /// 0 where the mix does not count bars.
    pub bars: u32,
    pub from_bpm: f64,
    pub to_bpm: f64,
    pub seconds: f64,
    /// The song seconds at the mix's start.
    pub from_sec: f64,
    pub to_sec: f64,
    /// What the pictures cover, in seconds from the mix's start.
    pub start: f64,
    pub end: f64,
    pub from: Deck,
    pub to: Deck,
    /// Every beat of the mix; every fourth starts a bar.
    pub beats: Vec<f64>,
    /// Whether the user set where the songs meet.
    pub is_placed: bool,
    /// What a drawing's length is counted in: "beat" or "sec".
    pub unit: String,
    pub lines: Vec<Line>,
    /// Why the mix is like this.
    pub reason: Option<String>,
    /// What was asked for and couldn't be done.
    pub warnings: Vec<String>,
    /// Why these songs have no loop mix; None when they have one.
    pub no_loop: Option<String>,
    /// The playing song is past this mix, which is the one for the next time.
    pub is_passed: bool,
    /// Whether both songs are analysed; without that nothing can be moved or drawn.
    pub is_analysed: bool,
    /// Automix's build-up is part of what the user saved: another length, beat match or place gives all of it back.
    pub has_build_up: bool,
    /// The first song's second from which the mix is heard, its tempo's way into it included.
    pub heard_from: f64,
    pub preset: String,
    pub length: u32,
    pub beat_match: String,
    pub is_locked: bool,
    pub shapes: Vec<Shape>,
    pub presets: Vec<String>,
    pub lengths: Vec<u32>,
    pub beat_matches: Vec<String>,
}

/// One song over the picture.
#[derive(Clone, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Deck {
    /// The sound in three bands, from 0 to 1 and evenly spaced over the whole picture.
    pub low: Vec<f32>,
    pub mid: Vec<f32>,
    pub high: Vec<f32>,
    pub curves: Vec<Curve>,
    /// Song seconds per second of the mix.
    pub rate: f64,
    /// The bar it is in at the mix's start, from 1; None also for a place that is saved in seconds alone.
    pub bar: Option<i32>,
    /// Where the song's bars start, and how long one is; 0 when it has none.
    pub first_bar: f64,
    pub bar_sec: f64,
    /// The song seconds it can be moved to.
    pub least: f64,
    pub most: f64,
    /// How long after the mix's start it comes in.
    pub late_sec: f64,
}

/// From 0 to 1, evenly spaced over the mix alone.
#[derive(Clone, Debug, PartialEq, Deserialize)]
pub struct Curve {
    pub name: String,
    pub heights: Vec<f32>,
}

/// A curve of points, of one song.
#[derive(Clone, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Line {
    pub curve: String,
    pub lane: String,
    pub outgoing: bool,
    pub points: Vec<Point>,
    /// The user drew it, not Automix.
    pub by_hand: bool,
}

#[derive(Clone, Copy, Debug, PartialEq, Deserialize, Serialize)]
pub struct Point {
    pub sec: f64,
    pub height: f64,
}

/// A curve and the shapes it can have.
#[derive(Clone, Debug, PartialEq, Deserialize)]
pub struct Shape {
    pub lane: String,
    pub now: String,
    pub names: Vec<String>,
}

#[derive(Debug, Deserialize)]
pub struct Moved {
    pub held: Option<Held>,
}

/// Why a song didn't get as far as it was to go.
#[derive(Clone, Copy, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Held {
    PlayedAlready,
    EndsBeforeFirst,
    StartsThere,
    EndsBeforeNext,
    NudgedEnough,
}

#[derive(Clone, Copy, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Refusal {
    TooManyPoints,
    LastPoint,
}

#[derive(Debug, Deserialize)]
pub struct Drawn {
    pub refused: Option<Refusal>,
}

#[derive(Debug, Deserialize)]
pub struct Preview {
    /// Seconds from the mix's start; None while it is being prepared.
    pub at: Option<f64>,
    pub failed: bool,
}

#[derive(Debug, Deserialize)]
pub struct Import {
    /// None when the file can't be read.
    pub imported: Option<Imported>,
}

#[derive(Clone, Copy, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ImportState {
    Refused,
    /// The user is asked about the mixes the file changes.
    Asks,
    Saved,
    Failed,
}

#[derive(Clone, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Imported {
    pub state: ImportState,
    pub name: Option<String>,
    pub refused: Option<String>,
    pub new: u32,
    pub same: u32,
    pub changes: Vec<String>,
    pub notes: Vec<String>,
    pub has_songs: bool,
}

#[derive(Debug, Deserialize)]
pub struct Exported {
    /// False when there are no mixes, None when the file can't be written.
    pub exported: Option<bool>,
}
