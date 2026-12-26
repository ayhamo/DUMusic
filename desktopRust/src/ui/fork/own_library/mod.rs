/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

//! The user's own music beside YouTube's: its library, its pages, its part of Home and of Search.

mod home;
mod library;
mod page;
mod search;

pub(crate) use home::{HomeParts, home_order_item, home_state};
pub(crate) use library::{LibraryRow, OwnLibraryPage};
pub(crate) use page::OwnPageView;
pub(crate) use search::{OwnSearch, others_heading};

use crate::{
    api::fork::own_library as api,
    components::media_row::{MediaRow, RowKind},
    models::{
        fork::own_library::{Order, Play},
        search::{Album, Found},
        track::Track,
    },
    t,
    ui::{
        fork::Page,
        menus::Act,
        nav::{self, Route},
        pages::picture,
        session,
        song_row::{RowOptions, song_row},
    },
};
use gpui_kit::*;

/// How many rows before the end of a list its next part is asked for.
const AHEAD: usize = 20;

fn label(order: Order) -> &'static str {
    match order {
        Order::Name => t!(title),
        Order::Artist => t!(artist),
        Order::Newest => t!(recently_added),
        Order::MostPlayed => t!(most_played),
        Order::RecentlyPlayed => t!(own_order_recent),
        Order::Random => t!(own_order_random),
        Order::Unsorted => t!(own_order_unsorted),
    }
}

fn opens(key: &str) -> impl Fn(&ClickEvent, &mut Window, &mut App) + 'static {
    let route = Route::Fork(Page::Own(key.to_owned()));
    move |_, _, cx| nav::open(route.clone(), cx)
}

fn play(tracks: Vec<Track>, index: usize, name: String, from: Option<String>, cx: &mut App) {
    let Some(client) = session::client(cx) else {
        return session::toast(t!(unavailable), cx);
    };
    let what = Play {
        tracks,
        index,
        name,
        from,
    };
    api::play(&client, what);
}

fn album_row(id: ElementId, album: &Album, cx: &App) -> MediaRow {
    let artists = album.artists.join(", ");
    MediaRow::new(id, RowKind::Playlist, album.title.clone())
        .subtitle(line(t!(album), &artists))
        .detail(album.year.clone())
        .artwork(picture(album.artwork.as_deref(), cx))
        .on_open(opens(&album.id))
}

/// Anything of the user's own as the app's lists show such a thing. `play` is for a song.
fn row(
    id: ElementId,
    found: &Found,
    play: impl FnOnce() -> Act,
    window: &mut Window,
    cx: &mut App,
) -> MediaRow {
    match found {
        Found::Song { track } | Found::Video { track } => {
            let options = RowOptions {
                play: Some(play()),
                ..RowOptions::default()
            };
            song_row(id, track, options, window, cx)
        }
        Found::Album(album) => album_row(id, album, cx),
        Found::Artist(artist) => MediaRow::new(id, RowKind::Artist, artist.name.clone())
            .artwork(picture(artist.artwork.as_deref(), cx))
            .on_open(opens(&artist.id)),
        Found::Playlist(list) | Found::Podcast(list) => {
            MediaRow::new(id, RowKind::Playlist, list.title.clone())
                .subtitle(line(t!(playlist), t!(you)))
                .artwork(picture(list.artwork.as_deref(), cx))
                .on_open(opens(&list.id))
        }
    }
}

/// The second line of a row, with two spaces before the bullet as everywhere in the app.
fn line(kind: &str, who: &str) -> String {
    if who.is_empty() {
        format!("{kind} ")
    } else {
        format!("{kind}  • {who}")
    }
}
