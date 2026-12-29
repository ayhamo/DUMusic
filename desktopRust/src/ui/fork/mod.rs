/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Our pages, sheets and rows, a folder for each part.

mod settings;
// own sources
pub(crate) mod own;
// own library
pub(crate) mod own_library;
// spotify
pub mod spotify;
// canvas
pub(super) mod canvas;
// mix
pub(crate) mod mix;
// queue
pub(crate) mod queue;
// addons
pub(super) mod addons;
// lyrics
pub(crate) mod awake;
pub(crate) mod lyrics;
// links
pub(crate) mod links;
// updates
pub(crate) mod updates;

use super::session;
use gpui_kit::*;

#[cfg(feature = "capture")]
pub use mix::overview_renders;
pub(crate) use settings::{GROUPS, group};

/// Our pages, which `nav::open(Route::Fork(..))` opens.
#[derive(Clone, Debug, PartialEq)]
pub enum Page {
    // own sources
    // own library
    OwnLibrary,
    /// An album, artist, playlist or genre by its key.
    Own(String),
    // spotify
    SpotifyLists,
    /// `link` when `id` is the address of a public list.
    SpotifyList {
        id: String,
        name: String,
        link: bool,
    },
    SpotifyHistory,
    SpotifySync,
    // canvas
    // mix
    // queue
    // addons
    // lyrics
    // links
    /// The address of a song, album, artist or list at Spotify or Apple Music.
    MusicLink(String),
    // updates
}

pub(super) fn build(page: &Page, _window: &mut Window, cx: &mut App) -> Option<AnyView> {
    match page {
        // own sources
        // own library
        Page::OwnLibrary => Some(cx.new(own_library::OwnLibraryPage::new).into()),
        Page::Own(id) => Some(cx.new(|cx| own_library::OwnPageView::new(id, cx)).into()),
        // spotify
        Page::SpotifyLists => Some(cx.new(spotify::SpotifyLists::new).into()),
        Page::SpotifyList { id, name, link } => {
            let (id, name, link) = (id.clone(), name.clone(), *link);
            Some(
                cx.new(|cx| spotify::SpotifyList::new(id, name, link, cx))
                    .into(),
            )
        }
        Page::SpotifyHistory => Some(cx.new(spotify::SpotifyHistory::new).into()),
        Page::SpotifySync => Some(cx.new(spotify::SpotifySync::new).into()),
        // canvas
        // mix
        // queue
        // addons
        // lyrics
        // links
        Page::MusicLink(address) => links::page_for(address, cx),
        // updates
    }
}

/// Our sheets and dialogs that can stand over every page.
pub(crate) fn sheets(cx: &mut App) -> Vec<AnyElement> {
    let mut all: Vec<AnyElement> = Vec::new();
    // mix
    all.extend(mix::sheets(cx));
    all
}

/// Says that something of a part is another now.
#[derive(Default)]
pub(crate) struct Parts;
struct Changed(String);
impl EventEmitter<Changed> for Parts {}

pub(crate) fn changed(part: String, cx: &mut App) {
    let parts = session::parts(cx);
    parts.update(cx, |_, cx| cx.emit(Changed(part)));
}

/// Calls `read` each time the server says that something of `part` is another now.
pub(crate) fn on_change<T: 'static>(
    part: &'static str,
    cx: &mut Context<T>,
    read: fn(&mut T, &mut Context<T>),
) {
    let parts = session::parts(cx);
    cx.subscribe(&parts, move |view, _, Changed(changed), cx| {
        if changed == part {
            read(view, cx);
        }
    })
    .detach();
}
