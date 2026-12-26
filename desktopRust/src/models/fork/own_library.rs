/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

//! The user's own music as the server tells of it.

use crate::models::{
    search::{Album, Found},
    track::Track,
};
use serde::{Deserialize, Serialize};
use std::collections::HashSet;

#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
pub enum List {
    Songs,
    Albums,
    Artists,
    Playlists,
    Genres,
    Radio,
}

impl List {
    pub const COUNT: usize = Self::Radio as usize + 1;
}

/// Songs and albums each know some of these.
#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
pub enum Order {
    Name,
    Artist,
    Newest,
    MostPlayed,
    RecentlyPlayed,
    Random,
    Unsorted,
}

#[derive(Clone, Debug, Default, Deserialize, PartialEq)]
pub struct Sources {
    /// Another one when there is other music in them.
    pub version: i32,
    pub sources: Vec<Source>,
}

#[derive(Clone, Debug, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Source {
    pub id: String,
    pub name: String,
    pub lists: Vec<List>,
    pub song_orders: Vec<Order>,
    pub album_orders: Vec<Order>,
    pub needs_login: bool,
    pub scanning: bool,
}

impl Sources {
    pub fn names(&self) -> String {
        let names: Vec<_> = self.sources.iter().map(|it| it.name.as_str()).collect();
        names.join(", ")
    }
}

impl Source {
    /// What of `list` it can put in order.
    pub fn orders(&self, list: List) -> &[Order] {
        match list {
            List::Songs => &self.song_orders,
            List::Albums => &self.album_orders,
            _ => &[],
        }
    }

    /// The list to show of it: the one shown of another source, if it has that too.
    pub fn list(&self, shown: List) -> List {
        if self.lists.is_empty() || self.lists.contains(&shown) {
            shown
        } else if self.lists.contains(&List::Songs) {
            List::Songs
        } else {
            self.lists[0]
        }
    }
}

/// Where the next part of a list begins.
#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
pub struct Next {
    pub offset: i32,
    pub limit: i32,
}

impl Next {
    pub const FIRST: Self = Self {
        offset: 0,
        limit: 100,
    };
}

#[derive(Clone, Debug, Deserialize, PartialEq)]
pub struct Genre {
    pub id: String,
    pub name: String,
}

#[derive(Deserialize)]
pub struct ListPart {
    pub items: Vec<Found>,
    pub genres: Vec<Genre>,
    pub next: Option<Next>,
}

/// A row of the library.
#[derive(Clone, Debug, PartialEq)]
pub enum Item {
    Found(Found),
    Genre(Genre),
}

impl Item {
    pub fn key(&self) -> &str {
        match self {
            Self::Found(found) => key(found),
            Self::Genre(genre) => &genre.id,
        }
    }
}

pub fn key(found: &Found) -> &str {
    match found {
        Found::Song { track } | Found::Video { track } => &track.video_id,
        Found::Album(album) => &album.id,
        Found::Artist(artist) => &artist.id,
        Found::Playlist(list) | Found::Podcast(list) => &list.id,
    }
}

/// Puts a part at the end. A server whose music changes between two parts may send something twice.
pub fn append(items: &mut Vec<Item>, part: ListPart) {
    let mut known: HashSet<String> = items.iter().map(|it| it.key().to_owned()).collect();
    let found = part.items.into_iter().map(Item::Found);
    let more = found.chain(part.genres.into_iter().map(Item::Genre));
    items.extend(more.filter(|it| known.insert(it.key().to_owned())));
}

#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
pub enum PageKind {
    Song,
    Album,
    Artist,
    Playlist,
    Genre,
    Cover,
    Radio,
}

/// An album, an artist, a playlist or a genre.
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct OwnPage {
    pub id: String,
    pub kind: PageKind,
    pub title: String,
    pub subtitle: String,
    pub artwork: Option<String>,
    pub songs: Vec<Track>,
    pub albums: Vec<Album>,
    pub next: Option<Next>,
    pub editable: bool,
    pub has_radio: bool,
    /// Whether it can be kept on this device.
    pub can_keep: bool,
}

#[derive(Deserialize)]
pub struct Songs {
    pub songs: Vec<Track>,
    pub next: Option<Next>,
}

#[derive(Clone, Debug, Deserialize, PartialEq)]
pub struct Shelf {
    pub source: String,
    pub name: String,
    pub order: Order,
    pub albums: Vec<Album>,
}

#[derive(Clone, Default, Deserialize)]
pub struct Hits {
    /// Of everything, for a search of everything.
    pub few: Vec<Found>,
    pub songs: Vec<Found>,
    pub albums: Vec<Found>,
    pub artists: Vec<Found>,
}

/// The kinds of a search that own music can answer.
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub enum HitKind {
    #[default]
    All,
    Songs,
    Albums,
    Artists,
    Other,
}

impl Hits {
    pub fn of(&self, kind: HitKind) -> &[Found] {
        match kind {
            HitKind::All => &self.few,
            HitKind::Songs => &self.songs,
            HitKind::Albums => &self.albums,
            HitKind::Artists => &self.artists,
            HitKind::Other => &[],
        }
    }
}

/// YouTube Music's place among the parts of Home.
pub const YOUTUBE: &str = "youtube";
pub const SPOTIFY: &str = "spotify";

/// Something of Home that has a place of its own there: a source by its id, or one of the two above.
#[derive(Clone, Debug, Deserialize, PartialEq)]
pub struct HomePart {
    pub id: String,
    /// A source's.
    pub name: Option<String>,
    /// Whether there is anything of it on Home.
    pub shown: bool,
}

/// The parts above YouTube Music's shelves, or those below them.
pub fn side(parts: &[HomePart], above: bool) -> impl Iterator<Item = &HomePart> {
    let youtube = parts.iter().position(|it| it.id == YOUTUBE);
    let youtube = youtube.unwrap_or(parts.len());
    let side = if above {
        &parts[..youtube]
    } else {
        parts.get(youtube + 1..).unwrap_or_default()
    };
    side.iter().filter(|it| it.shown)
}

/// `rows` with the one at `from` put at `to`.
pub fn moved<T: Clone>(rows: &[T], from: usize, to: usize) -> Vec<T> {
    let mut rows = rows.to_vec();
    if from < rows.len() {
        let row = rows.remove(from);
        rows.insert(to.min(rows.len()), row);
    }
    rows
}

#[derive(Serialize)]
pub struct Play {
    pub tracks: Vec<Track>,
    pub index: usize,
    pub name: String,
    /// The page they are played from.
    pub from: Option<String>,
}

#[derive(Deserialize)]
pub struct Radio {
    pub started: bool,
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::models::search::Artist;

    fn part(id: &str, shown: bool) -> HomePart {
        HomePart {
            id: id.into(),
            name: None,
            shown,
        }
    }

    #[test]
    fn a_part_of_home_stands_on_the_side_of_youtube_it_was_put() {
        let parts = [
            part("a", true),
            part(SPOTIFY, false),
            part(YOUTUBE, true),
            part("b", true),
        ];
        let ids = |above| {
            side(&parts, above)
                .map(|it| it.id.as_str())
                .collect::<Vec<_>>()
        };
        assert_eq!((ids(true), ids(false)), (vec!["a"], vec!["b"]));
        assert_eq!(side(&parts[..3], false).count(), 0);
    }

    #[test]
    fn a_moved_row_takes_the_place_it_was_dropped_on() {
        assert_eq!(moved(&[1, 2, 3], 0, 2), [2, 3, 1]);
        assert_eq!(moved(&[1, 2, 3], 2, 0), [3, 1, 2]);
        assert_eq!(moved(&[1, 2, 3], 1, 9), [1, 3, 2]);
        assert_eq!(moved(&[1, 2, 3], 9, 0), [1, 2, 3]);
    }

    #[test]
    fn what_comes_twice_stands_in_the_list_once() {
        let artist = |id: &str| {
            Found::Artist(Artist {
                id: id.into(),
                name: String::new(),
                artwork: None,
            })
        };
        let part = |ids: &[&str]| ListPart {
            items: ids.iter().map(|id| artist(id)).collect(),
            genres: Vec::new(),
            next: None,
        };
        let mut items = Vec::new();
        append(&mut items, part(&["a", "b"]));
        append(&mut items, part(&["b", "c", "c"]));
        assert_eq!(
            items.iter().map(Item::key).collect::<Vec<_>>(),
            ["a", "b", "c"]
        );
    }

    #[test]
    fn another_source_keeps_the_list_if_it_has_it() {
        let source = |lists| Source {
            id: String::new(),
            name: String::new(),
            lists,
            song_orders: Vec::new(),
            album_orders: Vec::new(),
            needs_login: false,
            scanning: false,
        };
        let both = source(vec![List::Albums, List::Songs]);
        assert_eq!(both.list(List::Albums), List::Albums);
        assert_eq!(both.list(List::Genres), List::Songs);
        assert_eq!(
            source(vec![List::Playlists]).list(List::Genres),
            List::Playlists
        );
        assert_eq!(source(Vec::new()).list(List::Genres), List::Genres);
    }
}
