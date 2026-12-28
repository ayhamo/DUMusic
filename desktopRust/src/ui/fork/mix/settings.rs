/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use super::files;
use crate::{
    components::setting::SettingItem,
    models::settings::keys,
    t,
    ui::pages::settings::{Rows, SettingsPage},
};
use gpui_kit::*;

/// Automix, with its rows there while it is on.
pub(crate) fn group(rows: &Rows, _: &SettingsPage, _: &mut Context<SettingsPage>) -> AnyElement {
    let casting = rows.settings.casting;
    let about = if casting {
        t!(not_available_while_casting)
    } else {
        t!(automix_v2_description)
    };
    let file = |id: &'static str, title: &'static str, info: &'static str, open: fn(&mut App)| {
        SettingItem::new(id, title, info)
            .small_subtitle()
            .on_click(move |_, _, cx| open(cx))
    };
    rows.group(t!(automix_v2))
        .row(
            rows.small_switch(keys::AUTOMIX_V2, t!(automix_v2), about)
                .enabled(!casting),
        )
        .rows(
            "automix-rows",
            rows.settings.on(keys::AUTOMIX_V2),
            vec![
                rows.small_switch(
                    keys::AUTOMIX_APPLE_BEATS,
                    t!(automix_apple_beats),
                    t!(automix_apple_beats_description),
                )
                .enabled(!casting),
                file(
                    "mix-files-import",
                    t!(mix_files_import),
                    t!(mix_files_import_description),
                    files::import,
                ),
                file(
                    "mix-files-export",
                    t!(mix_files_export),
                    t!(mix_files_export_description),
                    files::export,
                ),
            ],
            None,
        )
        .into_any_element()
}
