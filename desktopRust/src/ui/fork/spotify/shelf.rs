/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use super::{super::on_change, card};
use crate::{
    api,
    components::{
        section_header::SectionHeader,
        strip::{Strip, StripScroll},
    },
    models::fork::spotify::Card,
    t,
    ui::session,
};
use gpui_kit::*;

/// Discover Weekly, the Daily Mixes and the like, as a shelf of Home. It takes no room while it has none to show.
pub struct MadeForYou {
    mixes: Vec<Card>,
    strip: StripScroll,
    asking: Option<Task<()>>,
}

impl MadeForYou {
    pub fn new(cx: &mut Context<Self>) -> Self {
        session::on_ready(cx, Self::read_missing);
        on_change("spotify-mixes", cx, Self::read);
        let mut shelf = Self {
            mixes: Vec::new(),
            strip: StripScroll::default(),
            asking: None,
        };
        shelf.read_missing(cx);
        shelf
    }

    pub fn is_empty(&self) -> bool {
        self.mixes.is_empty()
    }

    /// For a start, or a Home that is loaded anew: what is there or on its way isn't asked for twice.
    pub fn read_missing(&mut self, cx: &mut Context<Self>) {
        if self.mixes.is_empty() && self.asking.is_none() {
            self.read(cx);
        }
    }

    fn read(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let mixes = api::fork::spotify::mixes(&client);
        self.asking = Some(cx.spawn(async move |shelf, cx| {
            let mixes = mixes.await;
            let _ = shelf.update(cx, |shelf, cx| {
                shelf.asking = None;
                // Without an answer the ones from before stay.
                if let Ok(mixes) = mixes {
                    shelf.mixes = mixes.lists;
                    cx.notify();
                }
            });
        }));
    }
}

impl Render for MadeForYou {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        if self.mixes.is_empty() {
            return div();
        }
        let mixes = self.mixes.iter().enumerate();
        let cards = mixes.map(|(at, mix)| card(("spotify-mix", at), mix, cx));
        div()
            .w_full()
            .pb(px(8.))
            .child(SectionHeader::new(
                "spotify-mixes-title",
                t!(spotify_made_for_you),
            ))
            .child(
                Strip::new(
                    "spotify-mixes",
                    div().items_start().children(cards),
                    self.strip.clone(),
                )
                .scrollbar(0., 16.),
            )
    }
}
