/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use super::files;
use crate::{
    components::setting::{SettingGroup, SettingItem},
    models::settings::keys,
    t,
    ui::pages::settings::Rows,
};
use gpui_kit::*;

/// The Audio group of the PC, over Playback.
pub(crate) fn with_audio(rows: &Rows, playback: SettingGroup) -> Div {
    let audio = rows
        .group(t!(audio))
        .row(rows.switch(
            keys::NORMALIZE_VOLUME,
            t!(normalize_volume),
            t!(balance_media_loudness),
        ))
        .row(rows.small_switch(
            keys::SURROUND_PASSTHROUGH,
            t!(fork_surround),
            t!(fork_surround_description),
        ));
    div().w_full().child(audio).child(playback)
}

/// The rows under Crossfade, the length first.
pub(crate) trait CrossfadeRows {
    fn with_ours(self, rows: &Rows) -> Self;
}

impl CrossfadeRows for Vec<SettingItem> {
    fn with_ours(self, rows: &Rows) -> Self {
        with_ours(self, rows)
    }
}

fn with_ours(mut all: Vec<SettingItem>, rows: &Rows) -> Vec<SettingItem> {
    let settings = &rows.settings;
    let casting = settings.casting;
    let mut ours = Vec::new();
    // Mix on the beat takes the place of the length the app works out by itself, which is 0.
    if settings.whole(keys::CROSSFADE_DURATION) == 0 {
        ours.push(
            rows.small_switch(keys::AUTOMIX_V2, t!(automix_v2), t!(automix_v2_description))
                .enabled(!casting),
        );
        if settings.on(keys::AUTOMIX_V2) {
            ours.push(
                rows.small_switch(
                    keys::AUTOMIX_APPLE_BEATS,
                    t!(automix_apple_beats),
                    t!(automix_apple_beats_description),
                )
                .enabled(!casting),
            );
            ours.push(
                SettingItem::new(
                    "mix-files-import",
                    t!(mix_files_import),
                    t!(mix_files_import_description),
                )
                .small_subtitle()
                .on_click(|_, _, cx| files::import(cx)),
            );
            ours.push(
                SettingItem::new(
                    "mix-files-export",
                    t!(mix_files_export),
                    t!(mix_files_export_description),
                )
                .small_subtitle()
                .on_click(|_, _, cx| files::export(cx)),
            );
        }
    }
    all.splice(1..1, ours);
    let skip = if casting {
        t!(not_available_while_casting)
    } else {
        t!(fork_crossfade_on_skip_description)
    };
    all.push(
        rows.small_switch(keys::CROSSFADE_ON_SKIP, t!(fork_crossfade_on_skip), skip)
            .enabled(!casting),
    );
    all
}
