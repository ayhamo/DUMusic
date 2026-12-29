/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The button in the player's capsule that opens the Automix overview, there while Automix is on.

use super::{show_transitions, words};
use crate::{
    api::fork::mix as api,
    components::{capsule, icon_button::IconButton, window_bar::named},
    icons::Icon,
    models::fork::mix::Queue,
    t,
    ui::{fork::on_change, session},
};
use gpui_kit::*;

/// How much wider the capsule is with the button.
const WIDTH: f32 = 48.;

struct Offer {
    now: Queue,
    reading: Task<()>,
}
struct Shared(Entity<Offer>);
impl Global for Shared {}

impl Offer {
    fn read(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let request = api::queue(&client);
        self.reading = cx.spawn(async move |this, cx| {
            let Ok(queue) = request.await else { return };
            let _ = this.update(cx, |this, cx| {
                if this.now != queue {
                    this.now = queue;
                    cx.notify();
                }
            });
        });
    }
}

/// Has `view` drawn again whenever Automix is switched on or off, and asks how it is now.
pub(crate) fn follow<V: 'static>(cx: &mut Context<V>) {
    if !cx.has_global::<Shared>() {
        let offer = cx.new(|cx| {
            on_change("mix", cx, Offer::read);
            Offer {
                now: Queue::default(),
                reading: Task::ready(()),
            }
        });
        // Once: a server that starts again only has it read again.
        cx.observe(&offer, |_, _, cx| cx.notify()).detach();
        cx.set_global(Shared(offer));
    }
    let offer = cx.global::<Shared>().0.clone();
    offer.update(cx, Offer::read);
}

pub(super) fn now(cx: &App) -> Queue {
    cx.try_global::<Shared>()
        .map_or_else(Queue::default, |shared| shared.0.read(cx).now)
}

/// The least that is left of the song in the capsule.
const LEAST_TRACK: f32 = 140.;

/// How much wider the button makes the capsule, and how much narrower the song in it is where the capsule does not fit
/// into `room`, down to [`LEAST_TRACK`]: in a still smaller window the last buttons are cut off, as without ours. Without the button SimpMusic's capsule stays as it is.
pub(crate) fn widths(room: f32, cx: &App) -> (f32, f32) {
    let offered = now(cx).is_offered;
    if offered {
        (WIDTH, given_up(room))
    } else {
        (0., 0.)
    }
}

fn given_up(room: f32) -> f32 {
    (capsule::WIDTH + WIDTH - room).clamp(0., capsule::TRACK_WIDTH - LEAST_TRACK)
}

pub(crate) fn button(ink: Hsla, mixing: Option<Hsla>, cx: &App) -> Option<impl IntoElement> {
    let now = now(cx);
    now.is_offered.then(|| {
        capsule::control(
            "automix",
            named(
                "automix-name",
                words::outlook(now.outlook),
                IconButton::new("automix", Icon::Automix, t!(transition_open))
                    .color(mixing.unwrap_or(ink))
                    .on_click(|_, _, cx| show_transitions(cx)),
            ),
        )
    })
}

#[cfg(test)]
mod tests {
    use super::{LEAST_TRACK, WIDTH, capsule, given_up};

    #[test]
    fn the_song_makes_room_for_the_button() {
        let whole = capsule::WIDTH + WIDTH;
        assert_eq!(given_up(whole), 0.);
        assert_eq!(given_up(f32::INFINITY), 0.);
        assert_eq!(given_up(whole - 100.), 100.);
        assert_eq!(given_up(300.), capsule::TRACK_WIDTH - LEAST_TRACK);
    }
}
