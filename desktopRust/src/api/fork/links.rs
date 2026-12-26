/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Spotify and Apple Music links.

use crate::{
    api::{Client, Request},
    models::fork::links::{LinkTarget, MusicLink},
};

/// Whether there is such a link in `text`.
pub fn read(client: &Client, text: &str) -> Request<MusicLink> {
    client.get("/fork/links/read", &[("text", text)])
}

/// Finds on YouTube Music what the link leads to.
pub fn open(client: &Client, address: &str) -> Request<LinkTarget> {
    client
        .patient()
        .get("/fork/links/open", &[("address", address)])
}
