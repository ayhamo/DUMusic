/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use super::super::Page;
use crate::{
    components::setting::SettingItem,
    models::settings::keys,
    t,
    ui::{
        nav::{self, Route},
        pages::settings::{Rows, SettingsPage},
    },
};
use gpui_kit::*;

pub(crate) fn group(rows: &Rows, _: &SettingsPage, _: &mut Context<SettingsPage>) -> AnyElement {
    let signed_in = rows.settings.accounts.spotify;
    let opens = |id: &'static str, title: &'static str, info: &'static str, page: Page| {
        SettingItem::new(id, title, info)
            .on_click(move |_, _, cx| nav::open(Route::Fork(page.clone()), cx))
    };
    rows.group(t!(spotify_library))
        .row(
            rows.switch(
                keys::SPOTIFY_PLAYLISTS,
                t!(spotify_playlists),
                t!(spotify_playlists_info),
            )
            .enabled(signed_in),
        )
        .row(
            rows.switch(
                keys::SPOTIFY_MIXES,
                t!(spotify_made_for_you),
                t!(spotify_mixes_info),
            )
            .enabled(signed_in),
        )
        .row(opens(
            "spotify-history",
            t!(spotify_history),
            t!(spotify_history_info),
            Page::SpotifyHistory,
        ))
        .row(opens(
            "spotify-sync",
            t!(spotify_sync),
            t!(spotify_sync_info),
            Page::SpotifySync,
        ))
        .into_any_element()
}
