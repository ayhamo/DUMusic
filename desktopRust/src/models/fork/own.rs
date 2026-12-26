/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The user's own music: its sources, what is kept of it on this device, and what is known of a song.

use serde::{Deserialize, Serialize};

/// Whether `id` is a song of the user's own, or a station of theirs.
pub fn is_own(id: &str) -> bool {
    id.starts_with("own:")
}

/// In the order they are offered.
#[derive(Clone, Copy, Debug, Deserialize, PartialEq, Serialize)]
pub enum Kind {
    Device,
    WebDav,
    Smb,
    Navidrome,
    Jellyfin,
    Emby,
    Plex,
}

impl Kind {
    pub const ALL: [Self; 7] = [
        Self::Device,
        Self::WebDav,
        Self::Smb,
        Self::Navidrome,
        Self::Jellyfin,
        Self::Emby,
        Self::Plex,
    ];

    /// What an address looks like.
    pub fn example(self) -> &'static str {
        match self {
            Self::Smb => "smb://server/share/folder",
            Self::WebDav => "https://server/dav/music",
            _ => "https://music.example.org",
        }
    }
}

#[derive(Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Sources {
    pub sources: Vec<Source>,
    /// Where this PC keeps its music, to begin with.
    pub music_folders: Vec<String>,
}

#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Source {
    pub id: String,
    pub kind: Kind,
    pub name: String,
    pub address: String,
    pub username: String,
    pub folders: Vec<String>,
    pub needs_login: bool,
    /// It looks through files, instead of asking a server that knows its music.
    pub scans: bool,
    pub scanning: bool,
    pub scanned: usize,
    pub scan_total: usize,
    pub problem: Option<String>,
    pub skipped_folders: usize,
    /// Its server keeps a queue for other devices.
    pub has_queue: bool,
}

#[derive(Deserialize)]
pub struct Check {
    pub good: bool,
}

/// How far adding a source is.
#[derive(Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Adding {
    pub busy: bool,
    pub done: bool,
    pub problem: Option<String>,
    /// Plex's page to sign in on, while the user is there.
    pub plex_page: Option<String>,
    pub plex_servers: Option<Vec<String>>,
}

/// What the user typed to add a source, or to change the one it `replaces`.
#[derive(Clone)]
pub struct Login {
    pub kind: Kind,
    pub name: String,
    pub address: String,
    pub username: String,
    pub password: String,
    pub folders: Vec<String>,
    pub replaces: Option<String>,
}

#[derive(Clone, Default, Deserialize)]
pub struct Kept {
    pub lists: Vec<KeptList>,
    pub have: usize,
    pub wanted: usize,
    pub size: String,
    pub whole: bool,
    pub working: bool,
    pub waiting: Option<String>,
    pub problem: Option<String>,
}

#[derive(Clone, Deserialize)]
pub struct KeptList {
    pub key: String,
    pub title: String,
    pub have: usize,
    pub wanted: usize,
    pub size: String,
    pub whole: bool,
    /// Its source has it no more.
    pub gone: bool,
}

/// What the menu of a song can offer.
#[derive(Clone, Copy, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SongMenu {
    pub has_info: bool,
    pub has_radio: bool,
    pub can_add: bool,
    pub can_keep: bool,
    pub kept: bool,
}

#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SongInfo {
    pub title: String,
    pub artists: String,
    pub album: Option<String>,
    pub year: Option<i32>,
    pub genres: String,
    pub plays: Option<i64>,
    pub file: String,
    pub source: String,
    /// None where songs have no stars.
    pub rating: Option<u32>,
    pub can_rate: bool,
}

impl SongInfo {
    /// The stars once `star` is pressed: the one it already has takes them away.
    pub fn pressed(&self, star: u32) -> u32 {
        if self.rating == Some(star) { 0 } else { star }
    }
}

/// A playlist on a server the song may go into.
#[derive(Clone, Deserialize)]
pub struct Playlist {
    pub key: String,
    pub name: String,
}

#[derive(Deserialize)]
pub struct Added {
    /// False when the playlist had the song already.
    pub added: bool,
}

#[derive(Deserialize)]
pub struct Elsewhere {
    pub offer: Option<Offer>,
}

/// What another device was playing.
#[derive(Clone, Deserialize)]
pub struct Offer {
    pub title: String,
    pub time: String,
    pub songs: usize,
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_second_press_on_its_star_takes_the_rating_away() {
        let info: SongInfo = serde_json::from_str(
            r#"{"title":"a","artists":"b","genres":"","file":"FLAC","source":"c","rating":3,"canRate":true}"#,
        )
        .unwrap();
        assert_eq!(info.pressed(3), 0);
        assert_eq!(info.pressed(4), 4);
    }
}
