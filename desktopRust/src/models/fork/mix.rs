/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use serde::Deserialize;

#[derive(Clone, Copy, Debug, Default, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Queue {
    pub is_offered: bool,
    pub can_restore: bool,
}

#[derive(Debug, Deserialize)]
pub struct Sorted {
    /// False when too few of the coming songs are analysed.
    pub sorted: bool,
}

#[derive(Debug, Deserialize)]
pub struct Upcoming {
    /// None: nothing comes next.
    pub transition: Option<Transition>,
}

#[derive(Clone, Debug, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Transition {
    pub from: String,
    pub to: String,
    pub from_title: String,
    pub to_title: String,
    pub is_first: bool,
    pub is_last: bool,
    /// None while one of the songs is not analysed.
    pub picture: Option<Picture>,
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
    pub bar_lines: Vec<f64>,
    pub notes: Vec<String>,
    pub preset: String,
    pub length: u32,
    pub beat_match: String,
    pub is_edited: bool,
    pub is_locked: bool,
    pub shapes: Vec<Shape>,
    pub presets: Vec<String>,
    pub lengths: Vec<u32>,
    pub beat_matches: Vec<String>,
}

/// One song over the picture, all from 0 to 1 and evenly spaced: the sound itself, its fader and its bass.
#[derive(Clone, Debug, PartialEq, Deserialize)]
pub struct Deck {
    pub sound: Vec<f32>,
    pub volume: Vec<f32>,
    pub bass: Vec<f32>,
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
    /// False: the song can't go further.
    pub moved: bool,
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
