/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The lyrics' offsets and a duet's sides.

use crate::{
    api::{Client, Request},
    models::fork::lyrics::{LyricsOffset, LyricsSides},
};
use serde_json::json;

pub fn sides(client: &Client) -> Request<LyricsSides> {
    client.get("/fork/lyrics/sides", &[])
}

/// Every offset that applies now: for all songs, for the one playing and for the output in use.
pub fn offsets(client: &Client) -> Request<Vec<LyricsOffset>> {
    client.get("/fork/lyrics/offsets", &[])
}

pub fn set_offset(client: &Client, offset: &LyricsOffset) -> Request<()> {
    client.post(
        "/fork/lyrics/offset",
        &json!({ "of": offset.of, "key": offset.key, "name": offset.name, "output": offset.output, "offsetMs": offset.offset_ms }),
    )
}
