/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

//! The queue's tools, the pages' orders, and what Home and Wrapped ask besides (route/fork/QueueRoutes.kt).

use crate::{
    api::{Client, Request},
    models::{
        fork::queue::{PageSort, QueueTools, SortedPage, WrappedYear},
        track::Track,
    },
};
use serde_json::{Value, json};

pub fn tools(client: &Client) -> Request<QueueTools> {
    client.get("/fork/queue", &[])
}

/// Takes back the last change to the queue.
pub fn undo(client: &Client) -> Request<()> {
    client.post("/fork/queue/undo", &Value::Null)
}

/// Puts the queue that plays aside.
pub fn save(client: &Client) -> Request<()> {
    client.post("/fork/queue/save", &Value::Null)
}

pub fn play(client: &Client, id: i64) -> Request<()> {
    client.post("/fork/queue/play", &json!({ "id": id }))
}

pub fn delete(client: &Client, id: i64) -> Request<()> {
    client.post("/fork/queue/delete", &json!({ "id": id }))
}

/// The order of these songs on the page `id`. A `sort` is the page's own from now on.
pub fn sort(
    client: &Client,
    id: &str,
    tracks: &[Track],
    sort: Option<PageSort>,
) -> Request<SortedPage> {
    let titles: Vec<_> = tracks.iter().map(|track| track.title.as_str()).collect();
    client.post_for(
        "/fork/queue/sort",
        &json!({ "id": id, "titles": titles, "sort": sort }),
    )
}

pub fn wrapped_year(client: &Client) -> Request<WrappedYear> {
    client.get("/fork/queue/wrapped", &[])
}

/// How long to wait before each new try, in milliseconds, for a Home that did not load.
pub fn home_pauses(client: &Client) -> Request<Vec<u64>> {
    client.get("/fork/queue/home-pauses", &[])
}
