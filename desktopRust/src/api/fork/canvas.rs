/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use crate::{
    api::{Client, Request},
    models::fork::canvas::{Picked, Playing, Settings, SongCanvas, Video},
};
use serde_json::json;

pub fn playing(client: &Client, id: &str) -> Request<Playing> {
    client.get("/fork/canvas/playing", &[("id", id)])
}

pub fn save_best_part(client: &Client, id: &str, start_ms: i64) -> Request<()> {
    client.post(
        "/fork/canvas/best-part",
        &json!({ "videoId": id, "startMs": start_ms }),
    )
}

pub fn forget_best_part(client: &Client, id: &str) -> Request<()> {
    client.post("/fork/canvas/best-part/forget", &json!({ "videoId": id }))
}

pub fn song(client: &Client, id: &str) -> Request<SongCanvas> {
    client.get("/fork/canvas/song", &[("id", id)])
}

pub fn switch_source(client: &Client, id: &str, source: &str, on: bool) -> Request<()> {
    client.post(
        "/fork/canvas/song/source",
        &json!({ "videoId": id, "source": source, "on": on }),
    )
}

pub fn pick_part(client: &Client, id: &str, start_ms: i64) -> Request<()> {
    client.post(
        "/fork/canvas/song/part",
        &json!({ "videoId": id, "startMs": start_ms }),
    )
}

pub fn reject(client: &Client, id: &str) -> Request<()> {
    client.post("/fork/canvas/song/reject", &json!({ "videoId": id }))
}

pub fn reset(client: &Client, id: &str) -> Request<()> {
    client.post("/fork/canvas/song/reset", &json!({ "videoId": id }))
}

pub fn videos(client: &Client, id: &str) -> Request<Vec<Video>> {
    client
        .patient()
        .get("/fork/canvas/song/videos", &[("id", id)])
}

/// Answers once the loop of `video` is made.
pub fn pick_video(client: &Client, id: &str, video: &str) -> Request<Picked> {
    client.patient().post_for(
        "/fork/canvas/song/video",
        &json!({ "videoId": id, "video": video }),
    )
}

pub fn settings(client: &Client) -> Request<Settings> {
    client.get("/fork/canvas/settings", &[])
}

pub fn set_order(client: &Client, order: &[String]) -> Request<()> {
    client.post("/fork/canvas/settings/order", &json!({ "order": order }))
}

pub fn set_limit(client: &Client, megabytes: i64) -> Request<()> {
    client.post(
        "/fork/canvas/settings/limit",
        &json!({ "megabytes": megabytes }),
    )
}

pub fn clear_loops(client: &Client) -> Request<()> {
    client.post("/fork/canvas/settings/clear", &json!({}))
}
