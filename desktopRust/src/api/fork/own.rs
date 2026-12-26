/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The user's own music: where it is, what is kept of it here, and what can be done with a song.

use crate::{
    api::{Client, Http, Request},
    models::fork::own::{
        Added, Adding, Check, Elsewhere, Kept, Login, Playlist, SongInfo, SongMenu, Sources,
    },
};
use serde_json::json;
use ureq::{Body, http::Response};

pub(in crate::api) fn cover(http: &Http, url: &str) -> Result<Response<Body>, ureq::Error> {
    let response = http.request("/fork/own/cover", Some(("url", url))).call()?;
    match response.status() {
        status if status.is_success() => Ok(response),
        status => Err(ureq::Error::StatusCode(status.as_u16())),
    }
}

pub fn sources(client: &Client) -> Request<Sources> {
    client.get("/fork/own/sources", &[])
}

/// Asks a source whether it is there, which may take as long as its server does.
pub fn check(client: &Client, id: &str) -> Request<Check> {
    client
        .patient()
        .post_for("/fork/own/sources/check", &json!({ "id": id }))
}

pub fn scan(client: &Client, id: &str) -> Request<()> {
    client.post("/fork/own/sources/scan", &json!({ "id": id }))
}

pub fn remove(client: &Client, id: &str) -> Request<()> {
    client
        .patient()
        .post("/fork/own/sources/remove", &json!({ "id": id }))
}

pub fn adding(client: &Client) -> Request<Adding> {
    client.get("/fork/own/adding", &[])
}

/// Tries it out, and keeps it once it works. [`adding`] says how that goes.
pub fn save(client: &Client, login: &Login) -> Request<()> {
    client.post(
        "/fork/own/adding/save",
        &json!({
            "kind": login.kind,
            "name": login.name,
            "address": login.address,
            "username": login.username,
            "password": login.password,
            "folders": login.folders,
            "replaces": login.replaces,
        }),
    )
}

pub fn sign_in_to_plex(client: &Client, name: &str, replaces: Option<&str>) -> Request<()> {
    client.post(
        "/fork/own/adding/plex",
        &json!({ "name": name, "replaces": replaces }),
    )
}

pub fn choose_plex_server(client: &Client, index: usize, name: &str) -> Request<()> {
    client.post(
        "/fork/own/adding/plex/server",
        &json!({ "index": index, "name": name }),
    )
}

pub fn stop_adding(client: &Client) -> Request<()> {
    client.post("/fork/own/adding/stop", &json!({}))
}

pub fn kept(client: &Client) -> Request<Kept> {
    client.get("/fork/own/kept", &[])
}

pub fn keep_song(client: &Client, key: &str, title: &str, cover: Option<&str>) -> Request<()> {
    client.post(
        "/fork/own/kept/keep",
        &json!({ "key": key, "title": title, "cover": cover }),
    )
}

/// Takes a song, album or playlist off this device.
pub fn unkeep(client: &Client, key: &str) -> Request<()> {
    client
        .patient()
        .post("/fork/own/kept/remove", &json!({ "key": key }))
}

pub fn unkeep_all(client: &Client) -> Request<()> {
    client
        .patient()
        .post("/fork/own/kept/remove-all", &json!({}))
}

pub fn check_kept(client: &Client) -> Request<()> {
    client.post("/fork/own/kept/check", &json!({}))
}

pub fn song_menu(client: &Client, id: &str) -> Request<SongMenu> {
    client.get("/fork/own/song", &[("id", id)])
}

pub fn song_info(client: &Client, id: &str) -> Request<SongInfo> {
    client.get("/fork/own/song/info", &[("id", id)])
}

pub fn rate(client: &Client, id: &str, stars: u32) -> Request<()> {
    client.post("/fork/own/song/rate", &json!({ "id": id, "stars": stars }))
}

pub fn playlists(client: &Client, song: &str) -> Request<Vec<Playlist>> {
    client.get("/fork/own/song/playlists", &[("id", song)])
}

pub fn add_to_playlist(client: &Client, song: &str, playlist: &str) -> Request<Added> {
    client.patient().post_for(
        "/fork/own/song/playlists/add",
        &json!({ "id": song, "playlist": playlist }),
    )
}

pub fn create_playlist(client: &Client, song: &str, name: &str) -> Request<()> {
    client.patient().post(
        "/fork/own/song/playlists/create",
        &json!({ "id": song, "name": name }),
    )
}

pub fn elsewhere(client: &Client) -> Request<Elsewhere> {
    client.get("/fork/own/continue", &[])
}

/// Looks whether another device played something since.
pub fn look_elsewhere(client: &Client) -> Request<()> {
    client.patient().post("/fork/own/continue/look", &json!({}))
}

pub fn go_on(client: &Client) -> Request<()> {
    client.post("/fork/own/continue/accept", &json!({}))
}

pub fn stay_here(client: &Client) -> Request<()> {
    client.post("/fork/own/continue/refuse", &json!({}))
}
