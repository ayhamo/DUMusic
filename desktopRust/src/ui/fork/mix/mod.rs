/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Best Mix and the transitions of the queue, and the files they come from and go to.

mod buttons;
mod controls;
mod files;
mod names;
pub(crate) mod pill;
mod settings;
mod sheet;
mod words;

pub(crate) use buttons::QueueButtons;
pub(crate) use settings::group;

use crate::{api::Request, ui::session};
use gpui_kit::*;

struct Mix {
    transitions: Entity<sheet::TransitionSheet>,
    files: Entity<files::MixFiles>,
}
impl Global for Mix {}

fn mix(cx: &mut App) -> &Mix {
    if !cx.has_global::<Mix>() {
        let files = cx.new(|_| files::MixFiles::default());
        let of = files.clone();
        let transitions = cx.new(|cx| sheet::TransitionSheet::new(&of, cx));
        cx.set_global(Mix { transitions, files });
    }
    cx.global::<Mix>()
}

/// What stands over the whole app. The overview is drawn when something in it changes, not with every frame of the window.
pub(super) fn sheets(cx: &mut App) -> [AnyElement; 2] {
    let mix = mix(cx);
    let whole = div()
        .absolute()
        .size_full()
        .top_0()
        .left_0()
        .style()
        .clone();
    [
        mix.transitions.clone().cached(whole).into_any_element(),
        mix.files.clone().into_any_element(),
    ]
}

/// How often the overview was drawn.
#[cfg(feature = "capture")]
pub fn overview_renders(cx: &App) -> usize {
    cx.try_global::<Mix>()
        .map_or(0, |mix| mix.transitions.read(cx).renders(cx))
}

/// The transition into the next song, and from there those after it.
pub(crate) fn show_transitions(cx: &mut App) {
    let sheet = mix(cx).transitions.clone();
    sheet.update(cx, sheet::TransitionSheet::show);
}

/// Hands the answer to `done`, or says why there is none.
fn answered<T: 'static>(
    request: Request<T>,
    cx: &mut App,
    done: impl FnOnce(T, &mut App) + 'static,
) {
    cx.spawn(async move |cx| {
        let answer = request.await;
        cx.update(|cx| match answer {
            Ok(answer) => done(answer, cx),
            Err(error) => session::fail(error, cx),
        });
    })
    .detach();
}
