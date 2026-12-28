/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The listener's own best part of the song playing.

use super::{close_with, playing, seek};
use crate::{
    api,
    components::{
        Act,
        fork::canvas::{Note, SaveButton, StartBar, StartRow},
        sheet::{Sheet, SheetRow},
        sheet_lists::SheetTitle,
    },
    icons::Icon,
    t,
    ui::{
        menus::{Me, Menu, end, post, show},
        player,
    },
};
use gpui_kit::*;
use std::rc::Rc;

const STEP_MS: i64 = 5_000;

struct BestPartSheet {
    me: Me,
    song: String,
    start_ms: i64,
    _song: Subscription,
}

pub(super) fn open(song: String, cx: &mut App) {
    let known = playing(cx).part.map(|part| part.start_ms);
    let start_ms = known.unwrap_or_else(|| position(cx));
    show(cx, |me, cx| BestPartSheet {
        _song: close_with(&song, cx, |sheet: &mut BestPartSheet, cx| {
            sheet.me.close(cx)
        }),
        me,
        song,
        start_ms,
    });
}

fn position(cx: &App) -> i64 {
    player::state(cx).read(cx).timeline.position_ms
}

impl BestPartSheet {
    fn start(&mut self, at: i64, cx: &mut Context<Self>) {
        let length = player::state(cx).read(cx).timeline.duration_ms;
        self.start_ms = at.clamp(0, length.max(0));
        cx.notify();
    }

    fn act(&self, act: fn(&mut Self, &mut Context<Self>), cx: &Context<Self>) -> Act {
        let sheet = cx.weak_entity();
        Rc::new(move |_, cx| {
            let _ = sheet.update(cx, act);
        })
    }

    fn save(&mut self, cx: &mut Context<Self>) {
        let (song, start) = (&self.song, self.start_ms);
        post(
            |client| api::fork::canvas::save_best_part(client, song, start),
            cx,
            |_| {},
        );
        self.me.close(cx);
    }

    fn forget(&mut self, cx: &mut Context<Self>) {
        post(
            |client| api::fork::canvas::forget_best_part(client, &self.song),
            cx,
            |_| {},
        );
        self.me.close(cx);
    }
}

impl Menu for BestPartSheet {
    fn dress(&self, sheet: Sheet, _: &App) -> Sheet {
        sheet.label(t!(your_best_part))
    }
}

impl Render for BestPartSheet {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let me = self.me;
        let own = playing(cx).part.filter(|part| part.own);
        let length_ms = player::state(cx).read(cx).timeline.duration_ms;
        let sheet = cx.weak_entity();
        div()
            .id("best-part-sheet")
            .child(SheetTitle::new(t!(your_best_part), move |_, cx| {
                me.close(cx)
            }))
            .child(Note {
                text: t!(best_part_sheet_info).into(),
                side: 20.,
            })
            .child(StartRow {
                start_ms: self.start_ms,
                back: self.act(|sheet, cx| sheet.start(sheet.start_ms - STEP_MS, cx), cx),
                forward: self.act(|sheet, cx| sheet.start(sheet.start_ms + STEP_MS, cx), cx),
                now: self.act(|sheet, cx| sheet.start(position(cx), cx), cx),
            })
            .child(StartBar {
                start_ms: self.start_ms,
                length_ms,
                width: Sheet::content_width(f32::from(window.viewport_size().width), cx),
                pick: Rc::new(move |at, _, cx| {
                    let _ = sheet.update(cx, |sheet, cx| sheet.start(at, cx));
                }),
            })
            .child(
                SheetRow::new("best-part-listen", Icon::PlayArrow, t!(best_part_listen)).on_click(
                    cx.listener(|sheet, _, _, cx| {
                        seek(&player::state(cx), sheet.start_ms, cx);
                    }),
                ),
            )
            .children(own.map(|part| {
                let forget = if part.has_other {
                    t!(best_part_forget)
                } else {
                    t!(best_part_remove)
                };
                SheetRow::new("best-part-forget", Icon::RestartAlt, forget)
                    .on_click(cx.listener(|sheet, _, _, cx| sheet.forget(cx)))
            }))
            .child(SaveButton(self.act(Self::save, cx)))
            .child(end())
    }
}
