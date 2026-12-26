/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The user's own music: its sources in Settings, the sheets of its songs, and what another device played.

mod adding;
mod kept;
mod resume;
mod song;
mod source;
mod state;

pub(crate) use resume::{look, offer};
pub(crate) use song::keep_row;
pub(in crate::ui) use song::rows;

use crate::{
    components::setting::SettingItem,
    models::{fork::own::Kind, settings::keys},
    t,
    ui::pages::settings::{Rows, SettingsPage},
};
use gpui_kit::*;

/// One row for each source, the one that adds another, and how their songs play.
pub(super) fn group(rows: &Rows, _: &SettingsPage, cx: &mut Context<SettingsPage>) -> AnyElement {
    let state = state::watch(cx);
    let state = state.read(cx);
    let sources = &state.sources.sources;
    let mut group = rows.group(t!(own_music));
    for source in sources {
        let id = source.id.clone();
        let row = SharedString::from(format!("own-source-{id}"));
        group = group.row(
            SettingItem::new(row, source.name.clone(), source::summary(source))
                .on_click(move |_, _, cx| source::open(id.clone(), cx)),
        );
    }
    let folders = state.sources.music_folders.clone();
    group = group.row(
        SettingItem::new(
            "own-add-source",
            t!(own_add_source),
            t!(own_add_source_info),
        )
        .on_click(move |_, _, cx| adding::open(None, folders.clone(), cx)),
    );
    if !sources.is_empty() {
        group = group.row(rows.switch(
            keys::OWN_IN_YOUTUBE_HISTORY,
            t!(own_history),
            t!(own_history_info),
        ));
    }
    if sources.iter().any(|source| source.kind != Kind::Device) {
        group = group
            .row(
                SettingItem::new("own-kept", t!(own_kept), kept::summary(&state.kept))
                    .on_click(|_, _, cx| kept::open(cx)),
            )
            .row(rows.switch(keys::OWN_LOAD_AHEAD, t!(own_ahead), t!(own_ahead_info)));
    }
    if sources.iter().any(|source| source.has_queue) {
        group = group.row(rows.switch(
            keys::OWN_CONTINUE_ELSEWHERE,
            t!(own_continue),
            t!(own_continue_info),
        ));
    }
    group.into_any_element()
}
