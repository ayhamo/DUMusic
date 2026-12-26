/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! How much later the lyrics run, for what.

use serde::{Deserialize, Serialize};

/// An offset together with what it is for.
#[derive(Clone, Debug, Deserialize, Serialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct LyricsOffset {
    /// "all" songs, the "song" or the "output" that `key` is of.
    pub of: String,
    pub key: String,
    /// What an output is called, and its kind.
    pub name: String,
    pub output: String,
    pub offset_ms: i32,
}

impl LyricsOffset {
    pub fn is_for_the_same(&self, other: &Self) -> bool {
        (&self.of, &self.key) == (&other.of, &other.key)
    }
}

#[derive(Deserialize)]
pub struct LyricsSides {
    /// Whether each singer of a duet stands on their own side.
    pub duets: bool,
}
