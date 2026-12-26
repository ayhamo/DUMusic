/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use serde::Deserialize;

/// The link in a text, if it is one of Spotify or Apple Music.
#[derive(Debug, Deserialize)]
pub struct MusicLink {
    pub address: Option<String>,
}

#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum LinkKind {
    Song,
    Album,
    Artist,
    Songs,
    NotFound,
    Missing,
    Unsupported,
}

/// What a link opens. `id` is what the kind calls for: a song, an album, an artist, or the address of a list.
#[derive(Clone, Debug, Deserialize)]
pub struct LinkTarget {
    pub kind: LinkKind,
    pub id: String,
    pub name: String,
}
