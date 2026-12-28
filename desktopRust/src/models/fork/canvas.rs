/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What the server says about the canvas and the best part (GET /fork/canvas/.., CanvasRoutes.kt).

use serde::Deserialize;

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Playing {
    /// Whether a song can have a canvas at all.
    pub has_sources: bool,
    /// Whether the button to the best part is on.
    pub best_parts: bool,
    pub part: Option<BestPart>,
}

#[derive(Clone, Debug, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct BestPart {
    pub start_ms: i64,
    /// The listener chose it.
    pub own: bool,
    /// One was found besides the listener's own.
    pub has_other: bool,
    /// Its place on the seek bar, 0 to 1.
    pub mark_at: Option<f32>,
    pub button_until_ms: i64,
}

#[derive(Clone, Debug, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct SongCanvas {
    pub sources: Vec<SongSource>,
    /// Where the loops to choose from start, in milliseconds.
    pub parts: Vec<i64>,
    /// The part and the video that show now.
    pub part: Option<i64>,
    pub video: Option<String>,
    pub can_pick_video: bool,
    pub can_reject: bool,
    pub can_reset: bool,
}

#[derive(Clone, Debug, Deserialize, PartialEq)]
pub struct SongSource {
    pub id: String,
    pub on: bool,
    pub showing: bool,
}

#[derive(Clone, Debug, Deserialize, PartialEq)]
pub struct Video {
    pub id: String,
    pub title: String,
    pub channel: String,
    pub seconds: i64,
}

#[derive(Clone, Copy, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Picked {
    pub makes_loop: bool,
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Settings {
    pub order: Vec<String>,
    pub limit_mb: i64,
    pub limits_mb: Vec<i64>,
    pub loops_bytes: i64,
}
