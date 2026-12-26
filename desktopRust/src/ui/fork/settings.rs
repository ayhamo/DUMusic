/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Our groups on the settings page, between Spotify and Discord, in this order.

use crate::ui::pages::settings::{Rows, SettingsPage};
use gpui_kit::*;

type Group = fn(&Rows, &SettingsPage, &mut Context<SettingsPage>) -> AnyElement;

const ALL: &[Group] = &[
    // addons
    super::addons::settings,
    // own sources
    super::own::group,
    // canvas
    super::canvas::group,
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
