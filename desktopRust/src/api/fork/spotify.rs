/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Spotify's playlists and mixes, corrected matches, the imported history and the two-way sync.

use crate::{
    api::{Client, Lines, Request, RequestFailure},
    models::{
        fork::spotify::{
            Cards, Choice, Choices, ClientId, Forecast, History, ListOutcome, Opened, Shown,
            SignIn, Songs, Sync, Trouble,
        },
        track::Track,
    },
};
use serde_json::json;
use std::path::PathBuf;

/// How the server says what it failed of.
pub fn trouble(error: &anyhow::Error) -> Trouble {
    match error.downcast_ref() {
        Some(RequestFailure::Status(403)) => Trouble::SignedOut,
        Some(RequestFailure::Status(429)) => Trouble::TooManyRequests,
        Some(RequestFailure::Status(503)) => Trouble::Offline,
        _ => Trouble::Other,
    }
}

pub fn shown(client: &Client) -> Request<Shown> {
    client.get("/fork/spotify/shown", &[])
}

/// Every request to Spotify waits for its turn, so none of these gives up early.
pub fn lists(client: &Client) -> Request<Cards> {
    client.patient().get("/fork/spotify/lists", &[])
}

pub fn mixes(client: &Client) -> Request<Cards> {
    client.patient().get("/fork/spotify/mixes", &[])
}

/// The list as it loads and changes, for as long as it is read. `link` when `id` is the address of a public one.
pub fn list(client: &Client, id: &str, link: bool) -> Lines<Opened> {
    let link = if link { "true" } else { "false" };
    client.lines("/fork/spotify/list", &[("id", id), ("link", link)])
}

/// Plays the opened list `id`, from the song `from` on.
pub fn play(client: &Client, id: &str, name: &str, from: Option<&str>, shuffle: bool) {
    client.play(
        "/fork/spotify/play",
        json!({ "id": id, "name": name, "videoId": from, "shuffle": shuffle }),
    );
}

/// What the search found for a song.
pub fn suggestions(client: &Client, key: &str) -> Request<Songs> {
    client.get("/fork/spotify/suggestions", &[("key", key)])
}

pub fn search(client: &Client, query: &str) -> Request<Songs> {
    client.get("/fork/spotify/search", &[("query", query)])
}

/// The user's choice for a song; None when YouTube Music doesn't have it.
pub fn correct(client: &Client, key: &str, track: Option<&Track>) -> Request<()> {
    client.post(
        "/fork/spotify/correct",
        &json!({ "key": key, "track": track }),
    )
}

pub fn history(client: &Client) -> Lines<History> {
    client.lines("/fork/spotify/history", &[])
}

pub fn import(client: &Client, paths: &[PathBuf]) -> Request<()> {
    client.post("/fork/spotify/history/import", &json!({ "paths": paths }))
}

pub fn undo(client: &Client, import: i64) -> Request<()> {
    client.post("/fork/spotify/history/undo", &json!({ "id": import }))
}

pub fn sync(client: &Client) -> Lines<Sync> {
    client.lines("/fork/spotify/sync", &[])
}

pub fn is_client_id(client: &Client, text: &str) -> Request<ClientId> {
    client.get("/fork/spotify/sync/client-id", &[("text", text)])
}

/// The browser says `thanks` once the user has agreed.
pub fn connect(client: &Client, id: &str, thanks: &str) -> Request<SignIn> {
    client.post_for(
        "/fork/spotify/sync/connect",
        &json!({ "clientId": id, "thanks": thanks }),
    )
}

pub fn stop_connecting(client: &Client) -> Request<()> {
    client.post("/fork/spotify/sync/stop-connecting", &json!({}))
}

pub fn disconnect(client: &Client) -> Request<()> {
    client.post("/fork/spotify/sync/disconnect", &json!({}))
}

pub fn choices(client: &Client) -> Request<Choices> {
    client.patient().get("/fork/spotify/sync/playlists", &[])
}

pub fn preview(client: &Client, choice: &Choice) -> Request<Forecast> {
    client
        .patient()
        .post_for("/fork/spotify/sync/preview", choice)
}

pub fn turn_on(client: &Client, choice: &Choice) -> Request<()> {
    client.post("/fork/spotify/sync/turn-on", choice)
}

pub fn turn_off(client: &Client) -> Request<()> {
    client.post("/fork/spotify/sync/turn-off", &json!({}))
}

pub fn sync_now(client: &Client) -> Request<()> {
    client.post("/fork/spotify/sync/now", &json!({}))
}

/// Agrees to the removals that `list` shows as held back.
pub fn allow_removals(client: &Client, list: &ListOutcome) -> Request<()> {
    client.post(
        "/fork/spotify/sync/allow-removals",
        &json!({ "id": list.id, "held": list.held }),
    )
}

pub fn start_over(client: &Client) -> Request<()> {
    client.post("/fork/spotify/sync/start-over", &json!({}))
}
