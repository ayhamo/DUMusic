/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The screen stays on while a song plays with its lyrics where they can be seen.

use crate::{fork::awake::stay_awake, ui::player};
use gpui_kit::*;

/// Whether the app's window can be seen, and whether the screen is kept on.
#[derive(Clone, Copy, Default)]
struct Awake {
    seen: bool,
    held: bool,
}
impl Global for Awake {}

/// Looks at it again with every change of the player or its lyrics.
pub(crate) fn install(cx: &mut App) {
    let (now, lyrics) = (player::state(cx), player::lyrics_state(cx));
    cx.observe(&now, |_, cx| look(cx)).detach();
    cx.observe(&lyrics, |_, cx| look(cx)).detach();
}

pub(crate) fn window_seen(seen: bool, cx: &mut App) {
    if cx.default_global::<Awake>().seen != seen {
        cx.global_mut::<Awake>().seen = seen;
        look(cx);
    }
}

fn look(cx: &mut App) {
    let awake = *cx.default_global::<Awake>();
    let (now, lyrics) = (player::state(cx), player::lyrics_state(cx));
    let (now, lyrics) = (now.read(cx), lyrics.read(cx));
    let shown = now.is_open() || lyrics.full_window;
    let wanted = awake.seen && shown && now.player.is_playing && lyrics.document().is_some();
    if wanted != awake.held {
        cx.global_mut::<Awake>().held = wanted;
        stay_awake(wanted);
    }
}
