/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Add-ons, where the song playing comes from, and lossless files.

use crate::{
    api::{Client, Request},
    models::{
        fork::addons::{Addon, Agent, Answer, Limits, Saving, SongSource},
        lyrics::Lyrics,
    },
};
use serde_json::json;

pub fn list(client: &Client) -> Request<Vec<Addon>> {
    client.get("/fork/addons", &[])
}

/// `address` holds the user's own key.
pub fn add(client: &Client, address: &str) -> Request<Answer> {
    client.post_for("/fork/addons/add", &json!({ "address": address }))
}

/// Asks the add-on again what it is called and what it has.
pub fn refresh(client: &Client, id: &str) -> Request<Answer> {
    client.post_for("/fork/addons/refresh", &json!({ "id": id }))
}

pub fn order(client: &Client, ids: &[String]) -> Request<()> {
    client.post("/fork/addons/order", &json!({ "ids": ids }))
}

pub fn switch(client: &Client, id: &str, on: bool) -> Request<()> {
    client.post("/fork/addons/switch", &json!({ "id": id, "enabled": on }))
}

pub fn quality(client: &Client, id: &str, quality: Option<&str>) -> Request<()> {
    client.post(
        "/fork/addons/quality",
        &json!({ "id": id, "quality": quality }),
    )
}

pub fn agent(client: &Client, id: &str, agent: Agent) -> Request<()> {
    client.post("/fork/addons/agent", &json!({ "id": id, "agent": agent }))
}

pub fn limits(client: &Client, id: &str, limits: Limits) -> Request<()> {
    client.post(
        "/fork/addons/limits",
        &json!({ "id": id, "limits": limits }),
    )
}

pub fn remove(client: &Client, id: &str) -> Request<()> {
    client.post("/fork/addons/remove", &json!({ "id": id }))
}

/// Ends a pause.
pub fn retry(client: &Client, id: &str) -> Request<()> {
    client.post("/fork/addons/retry", &json!({ "id": id }))
}

pub fn source(client: &Client, song: &str) -> Request<SongSource> {
    client.get("/fork/addons/source", &[("videoId", song)])
}

/// Of the song playing.
pub fn choose(client: &Client, source: Option<&str>) -> Request<()> {
    client.post("/fork/addons/source", &json!({ "source": source }))
}

/// Asks the add-ons for the song playing afresh.
pub fn upgrade(client: &Client) -> Request<()> {
    client.post("/fork/addons/upgrade", &json!({}))
}

pub fn saving(client: &Client) -> Request<Saving> {
    client.get("/fork/addons/saving", &[])
}

pub struct Song {
    pub video_id: String,
    pub title: String,
    pub artists: Vec<String>,
    pub album: Option<String>,
    pub seconds: Option<i32>,
    pub cover: Option<String>,
    pub lyrics: Option<Lyrics>,
}

pub fn save(client: &Client, song: &Song) -> Request<()> {
    client.post(
        "/fork/addons/save",
        &json!({
            "videoId": song.video_id,
            "title": song.title,
            "artists": song.artists,
            "album": song.album,
            "durationSeconds": song.seconds,
            "coverUrl": song.cover,
            "lyrics": song.lyrics,
        }),
    )
}

pub fn cancel_save(client: &Client) -> Request<()> {
    client.post("/fork/addons/save/cancel", &json!({}))
}
