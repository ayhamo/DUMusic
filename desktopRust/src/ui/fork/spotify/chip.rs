/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use super::super::{Page, on_change};
use crate::{
    api,
    components::chip::Chip,
    t,
    ui::{
        nav::{self, Route},
        session,
    },
};
use gpui_kit::*;

/// Leads from the library to the playlists on Spotify, for whoever has turned them on.
pub(crate) struct SpotifyChip {
    shown: bool,
    asking: Task<()>,
}

impl SpotifyChip {
    pub(crate) fn new(cx: &mut Context<Self>) -> Self {
        session::on_ready(cx, Self::read);
        on_change("spotify", cx, Self::read);
        let mut chip = Self {
            shown: false,
            asking: Task::ready(()),
        };
        chip.read(cx);
        chip
    }

    fn read(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let shown = api::fork::spotify::shown(&client);
        self.asking = cx.spawn(async move |chip, cx| {
            if let Ok(shown) = shown.await {
                let _ = chip.update(cx, |chip, cx| {
                    chip.shown = shown.playlists;
                    cx.notify();
                });
            }
        });
    }
}

impl Render for SpotifyChip {
    fn render(&mut self, _: &mut Window, _: &mut Context<Self>) -> impl IntoElement {
        div().children(self.shown.then(|| {
            Chip::new("library-spotify", t!(spotify_playlists))
                .over_content()
                .on_click(|_, _, cx| nav::open(Route::Fork(Page::SpotifyLists), cx))
        }))
    }
}
