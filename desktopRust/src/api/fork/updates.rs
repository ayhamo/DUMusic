/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The updates of this app.

use crate::{
    api::{Client, Request},
    models::fork::updates::Update,
};
use serde_json::json;

/// None where there is nothing to update from: outside the portable app.
pub fn state(client: &Client) -> Request<Option<Update>> {
    client.get("/fork/updates/state", &[])
}

pub fn check(client: &Client) -> Request<()> {
    client.post("/fork/updates/check", &json!({}))
}

/// The window is there and has reached its server: this version works.
pub fn started(client: &Client) -> Request<()> {
    client.post("/fork/updates/started", &json!({}))
}
