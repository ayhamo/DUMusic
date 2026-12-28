/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Fork settings: our groups on the settings page, together under one heading, in this order.

use crate::{
    components::text::Text,
    models::settings::keys,
    t,
    theme::{Theme, typography::Role},
    ui::pages::settings::{Rows, SettingsPage},
};
use gpui_kit::*;

type Group = fn(&Rows, &SettingsPage, &mut Context<SettingsPage>) -> AnyElement;

const ALL: &[Group] = &[
    heading,
    // mix
    super::mix::group,
    // canvas
    super::canvas::group,
    playback,
    // addons
    super::addons::settings,
    // own sources
    super::own::group,
    // spotify
    super::spotify::group,
];
pub(crate) const GROUPS: usize = ALL.len();

pub(crate) fn group(
    index: usize,
    rows: &Rows,
    page: &SettingsPage,
    cx: &mut Context<SettingsPage>,
) -> AnyElement {
    ALL[index](rows, page, cx)
}

/// Over all of them. A search shows only what it finds.
fn heading(rows: &Rows, _: &SettingsPage, cx: &mut Context<SettingsPage>) -> AnyElement {
    if !rows.query.trim().is_empty() {
        return div().into_any_element();
    }
    let ink = Theme::current(cx).scheme.on_surface_variant;
    div()
        .w_full()
        .px(px(16.))
        .pt(px(40.))
        .child(Text::new(t!(fork_settings)).role(Role::TitleLarge))
        .child(
            Text::new(t!(fork_settings_info))
                .role(Role::BodySmall)
                .color(ink),
        )
        .into_any_element()
}

fn playback(rows: &Rows, _: &SettingsPage, _: &mut Context<SettingsPage>) -> AnyElement {
    let casting = rows.settings.casting;
    // Automix switches crossfade on, so this is on with either.
    let blends = rows.settings.on(keys::CROSSFADE);
    let skip = if casting {
        t!(not_available_while_casting)
    } else if !blends {
        t!(fork_crossfade_on_skip_needs)
    } else {
        t!(fork_crossfade_on_skip_description)
    };
    rows.group(t!(fork_playback_lyrics))
        .row(rows.switch(
            keys::NORMALIZE_VOLUME,
            t!(normalize_volume),
            t!(balance_media_loudness),
        ))
        .row(rows.small_switch(
            keys::SURROUND_PASSTHROUGH,
            t!(fork_surround),
            t!(fork_surround_description),
        ))
        .row(
            rows.small_switch(keys::CROSSFADE_ON_SKIP, t!(fork_crossfade_on_skip), skip)
                .enabled(!casting && blends),
        )
        .row(rows.switch(
            keys::DUET_SIDES,
            t!(lyrics_duet_sides),
            t!(lyrics_duet_sides_description),
        ))
        .into_any_element()
}
