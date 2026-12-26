/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Where this one song comes from, now and later.

use super::{Book, book, change};
use crate::{
    api::fork::addons as api,
    components::{fork::addons::note, sheet::SheetRow, sheet_lists::SheetTitle},
    icons::Icon,
    models::fork::addons::YOUTUBE,
    t,
    ui::{
        menus::{Me, Menu, end, post_for, show},
        session::{self, Playing},
    },
};
use gpui_kit::*;

struct SourceSheet {
    me: Me,
    book: Entity<Book>,
    song: String,
    chosen: Option<String>,
    _seen: [Subscription; 2],
}

pub(super) fn open(song: String, cx: &mut App) {
    let book = book(cx);
    show(cx, |me, cx| {
        let sheet = cx.weak_entity();
        post_for(
            |client| api::source(client, &song),
            cx,
            move |answer, cx| {
                let _ = sheet.update(cx, |sheet: &mut SourceSheet, cx| {
                    sheet.chosen = answer.source;
                    cx.notify();
                });
            },
        );
        SourceSheet {
            me,
            _seen: [
                cx.observe(&book, |_, _, cx| cx.notify()),
                cx.observe(&session::playing(cx), SourceSheet::follow),
            ],
            book,
            song,
            chosen: None,
        }
    });
}

impl SourceSheet {
    /// What is chosen here is for the song playing, so the sheet goes with it.
    fn follow(&mut self, playing: Entity<Playing>, cx: &mut Context<Self>) {
        let player = playing.read(cx).player.as_ref();
        let now = player.and_then(|player| player.addon.as_ref());
        if now.is_none_or(|now| now.video_id != self.song) {
            let me = self.me;
            cx.defer(move |cx| me.close(cx));
        }
    }
}

impl Menu for SourceSheet {}

impl Render for SourceSheet {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let me = self.me;
        let mut sources: Vec<(Option<String>, SharedString)> = vec![
            (None, t!(addons_source_auto).into()),
            (Some(YOUTUBE.to_owned()), "YouTube".into()),
        ];
        let addons = self.book.read(cx).list().iter().filter(|addon| addon.on());
        sources.extend(addons.map(|addon| (Some(addon.id.clone()), addon.name.clone().into())));
        div()
            .id("song-source-sheet")
            .child(SheetTitle::new(t!(addons_song_source), move |_, cx| {
                me.close(cx)
            }))
            .child(note(t!(addons_song_source_info), cx))
            .children(sources.into_iter().enumerate().map(|(at, (id, name))| {
                let symbol = if id == self.chosen {
                    Icon::Check
                } else {
                    Icon::Headphones
                };
                SheetRow::new(("song-source", at), symbol, name).on_click(move |_, _, cx| {
                    change(|client| api::choose(client, id.as_deref()), cx);
                    me.close(cx);
                })
            }))
            .child(end())
    }
}
