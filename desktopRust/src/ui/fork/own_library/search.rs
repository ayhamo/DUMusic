/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

//! What a search finds in the user's own music, above YouTube's results.

use super::{api, play, row};
use crate::{
    artwork::Artwork,
    components::fork::own_library::OwnHeading,
    models::{
        fork::own_library::{HitKind, Hits, key},
        search::Found,
    },
    t,
    ui::{fork::on_change, menus::Act, session},
};
use gpui_kit::*;
use std::rc::Rc;

#[derive(Default)]
pub(crate) struct OwnSearch {
    text: String,
    hits: Hits,
    kind: HitKind,
    searching: Option<Task<()>>,
    /// `hits` are what was found for `text`.
    answered: bool,
}

impl OwnSearch {
    pub fn new(cx: &mut Context<Self>) -> Self {
        // With other music in the sources the same words can be searched for again.
        on_change("own-library", cx, |own, _| own.answered = false);
        Self::default()
    }

    pub fn search(&mut self, text: &str, cx: &mut Context<Self>) {
        if self.text != text {
            self.text = text.to_owned();
            self.hits = Hits::default();
            self.searching = None;
            self.answered = false;
            cx.notify();
        } else if self.answered || self.searching.is_some() {
            return;
        }
        let Some(client) = session::client(cx) else {
            return;
        };
        let request = api::search(&client, text);
        self.searching = Some(cx.spawn(async move |own, cx| {
            let answer = request.await;
            let _ = own.update(cx, |own, cx| {
                own.searching = None;
                if let Ok(hits) = answer {
                    own.hits = hits;
                    own.answered = true;
                    cx.notify();
                }
            });
        }));
    }

    /// Shows what was found of `kind`. Gives whether there is any.
    pub fn show(&mut self, kind: HitKind, cx: &mut Context<Self>) -> bool {
        if self.kind != kind {
            self.kind = kind;
            cx.notify();
        }
        !self.hits.of(kind).is_empty()
    }
}

/// Says that YouTube's results follow, where own ones stand above them.
pub(crate) fn others_heading(own: &OwnSearch) -> Option<OwnHeading> {
    (!own.hits.of(own.kind).is_empty()).then(|| OwnHeading(t!(spotify_sync_youtube).into()))
}

/// One that was found plays by itself.
fn plays(found: &Found) -> Act {
    let track = found.track().cloned();
    Rc::new(move |_, cx| {
        if let Some(track) = track.clone() {
            let name = track.title.clone();
            play(vec![track], 0, name, None, cx);
        }
    })
}

impl Render for OwnSearch {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        Artwork::begin(&session::artwork(cx), window, cx);
        let hits = self.hits.of(self.kind);
        let rows: Vec<_> = hits
            .iter()
            .map(|found| {
                let id = SharedString::from(format!("own-hit-{}", key(found)));
                let row = row(id.into(), found, || plays(found), window, cx);
                div().w_full().px(px(4.)).child(row)
            })
            .collect();
        div()
            .w_full()
            .children((!rows.is_empty()).then(|| OwnHeading(t!(own_music).into())))
            .children(rows)
    }
}
