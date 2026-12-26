/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use crate::models::track::Track;
use serde::{Deserialize, Serialize};
use std::collections::BTreeSet;

/// What went wrong, as far as the user can do something about it.
#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
pub enum Trouble {
    SignedOut,
    TooManyRequests,
    Offline,
    Other,
}

/// What of Spotify the app shows outside its own pages.
#[derive(Clone, Copy, Debug, Default, Deserialize, PartialEq)]
pub struct Shown {
    pub playlists: bool,
    pub mixes: bool,
}

#[derive(Debug, Deserialize)]
pub struct Cards {
    pub lists: Vec<Card>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Card {
    pub id: String,
    pub name: String,
    pub owner: Option<String>,
    pub image_url: Option<String>,
    pub is_liked_songs: bool,
}

#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
pub enum Found {
    Looking,
    Sure,
    Guess,
    Missing,
}

/// A line about an opened list; `rows` are only those that changed since the one before.
#[derive(Clone, Debug, Deserialize)]
pub struct Opened {
    pub count: usize,
    pub playable: usize,
    pub working: bool,
    pub trouble: Option<Trouble>,
    pub complete: bool,
    pub rows: Vec<Row>,
}

/// `shown` is Spotify's song as a row draws it, `track` what plays.
#[derive(Clone, Debug, Deserialize)]
pub struct Row {
    pub at: usize,
    pub artists: String,
    pub found: Found,
    pub key: Option<String>,
    pub shown: Track,
    pub track: Option<Track>,
}

#[derive(Debug, Deserialize)]
pub struct Songs {
    pub tracks: Vec<Track>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct History {
    pub reading: Option<Reading>,
    pub undoing: bool,
    pub outcome: Option<Outcome>,
    pub imports: Vec<Import>,
    pub songs_to_find: u32,
    pub unmatched: Vec<Unmatched>,
}

impl History {
    pub fn busy(&self) -> bool {
        self.reading.is_some() || self.undoing
    }
}

#[derive(Clone, Copy, Debug, Deserialize)]
pub struct Reading {
    pub read: u32,
    pub added: u32,
}

#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
pub enum Outcome {
    Imported,
    NothingNew,
    NoHistory,
    Failed,
    Undone,
    UndoFailed,
}

#[derive(Clone, Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Import {
    pub id: i64,
    pub started_at_ms: i64,
    pub files: String,
    pub added: u32,
    pub already_there: u32,
    pub damaged_files: Vec<String>,
    pub counted: u32,
    pub waiting: u32,
    pub too_short: u32,
}

/// A song of the history that is not counted, with the one it might be.
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Unmatched {
    pub key: String,
    pub title: String,
    pub artists: String,
    pub plays: u32,
    pub guess_id: Option<String>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Sync {
    pub redirect_address: String,
    /// None while not connected.
    pub account: Option<String>,
    pub connection_ended: bool,
    pub connecting: bool,
    pub connect_trouble: Option<ConnectTrouble>,
    pub choice: Choice,
    pub running: bool,
    pub report: Option<Report>,
}

#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
pub enum ConnectTrouble {
    Refused,
    PortTaken,
    Failed,
}

/// What to sync.
#[derive(Clone, Debug, Default, Deserialize, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Choice {
    pub likes: bool,
    pub all_playlists: bool,
    pub spotify_ids: BTreeSet<String>,
    pub youtube_ids: BTreeSet<String>,
    pub removals: bool,
}

impl Choice {
    pub fn any(&self) -> bool {
        self.likes
            || self.all_playlists
            || !self.spotify_ids.is_empty()
            || !self.youtube_ids.is_empty()
    }
}

#[derive(Debug, Deserialize)]
pub struct ClientId {
    pub valid: bool,
}

/// Spotify's page to agree on.
#[derive(Debug, Deserialize)]
pub struct SignIn {
    pub address: Option<String>,
}

/// The playlists to choose from.
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Choices {
    pub on_spotify: Vec<Named>,
    pub on_you_tube: Vec<Named>,
}

#[derive(Clone, Debug, Deserialize)]
pub struct Named {
    pub id: String,
    pub name: String,
}

/// What a sync would do.
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Forecast {
    pub likes: Option<Likes>,
    pub joined: Vec<String>,
    pub new_on_you_tube: Vec<String>,
    pub new_on_spotify: Vec<String>,
}

#[derive(Clone, Copy, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Likes {
    /// One of the two lists can't be read whole.
    pub unreadable: bool,
    pub on_both: u32,
    pub only_spotify: u32,
    pub only_you_tube: u32,
}

/// What the last sync did.
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Report {
    pub at_ms: i64,
    pub lists: Vec<ListOutcome>,
    pub problem: Option<Problem>,
    pub paused_until_ms: i64,
}

#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
pub enum Problem {
    NotConnected,
    NotSignedInToYouTube,
    OtherSpotifyAccount,
    OtherYouTubeAccount,
    Paused,
    Failed,
}

#[derive(Clone, Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ListOutcome {
    pub id: String,
    /// None for liked songs, and when it is about all playlists.
    pub name: Option<String>,
    pub is_likes: bool,
    pub added_to_spotify: u32,
    pub added_to_you_tube: u32,
    pub removed_from_spotify: u32,
    pub removed_from_you_tube: u32,
    pub held_removals: u32,
    pub held: BTreeSet<String>,
    pub not_on_you_tube: u32,
    pub not_on_spotify: u32,
    pub unfinished: bool,
    pub untouched: Option<Reason>,
}

#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
pub enum Reason {
    PartialListing,
    SuspiciouslyEmpty,
    DeletedByUser,
    Failed,
}
