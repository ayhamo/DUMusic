/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The sheet that says which song of YouTube Music one of Spotify is.

use super::{Wanted, note, trouble_text};
use crate::{
    api::{self, Request},
    components::{
        media_row::{MediaRow, RowKind},
        menu_parts::SheetTitle,
        progress::Progress,
        sheet::{Sheet, SheetList, SheetRow},
        text_field::SheetSearchField,
    },
    icons::{Icon, icon},
    models::{
        fork::spotify::{Songs, Trouble},
        track::Track,
    },
    t,
    theme::Theme,
    ui::{
        menus::{Me, Menu, end, show},
        pages::picture,
        session,
    },
};
use gpui_kit::{prelude::FluentBuilder as _, *};
use std::rc::Rc;

pub(super) fn open(wanted: Wanted, cx: &mut App) {
    show(cx, |me, cx| Correct::new(me, wanted, cx));
}

struct Correct {
    me: Me,
    wanted: Wanted,
    query: SharedString,
    songs: Rc<Vec<Track>>,
    trouble: Option<Trouble>,
    /// Under way: the search, or the choice being kept.
    work: Option<Task<()>>,
    list: SheetList,
}

impl Correct {
    fn new(me: Me, wanted: Wanted, cx: &mut Context<Self>) -> Self {
        let query = format!("{} {}", wanted.title, wanted.artists);
        let mut sheet = Self {
            me,
            query: query.trim().to_owned().into(),
            songs: Rc::default(),
            trouble: None,
            work: None,
            list: SheetList::default(),
            wanted,
        };
        if let Some(client) = session::client(cx) {
            let found = api::fork::spotify::suggestions(&client, &sheet.wanted.key);
            sheet.look(found, cx);
        }
        sheet
    }

    fn look(&mut self, found: Request<Songs>, cx: &mut Context<Self>) {
        self.trouble = None;
        self.songs = Rc::default();
        self.work = Some(cx.spawn(async move |sheet, cx| {
            let answer = found.await;
            let _ = sheet.update(cx, |sheet, cx| {
                sheet.work = None;
                match answer {
                    Ok(found) => sheet.songs = Rc::new(found.tracks),
                    Err(error) => sheet.trouble = Some(api::fork::spotify::trouble(&error)),
                }
                cx.notify();
            });
        }));
        cx.notify();
    }

    fn search(&mut self, cx: &mut Context<Self>) {
        let query = self.query.trim();
        if let Some(client) = session::client(cx).filter(|_| !query.is_empty()) {
            let found = api::fork::spotify::search(&client, query);
            self.look(found, cx);
        }
    }

    /// Keeps the choice; the pages hear of it from the server.
    fn choose(&mut self, track: Option<&Track>, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let kept = api::fork::spotify::correct(&client, &self.wanted.key, track);
        self.trouble = None;
        self.work = Some(cx.spawn(async move |sheet, cx| {
            let answer = kept.await;
            let _ = sheet.update(cx, |sheet, cx| {
                sheet.work = None;
                match answer {
                    Ok(()) => sheet.me.close(cx),
                    Err(error) => sheet.trouble = Some(api::fork::spotify::trouble(&error)),
                }
                cx.notify();
            });
        }));
        cx.notify();
    }

    fn song(&self, at: usize, track: &Track, cx: &mut Context<Self>) -> MediaRow {
        let image = track.thumbnails.as_ref().and_then(|images| images.last());
        let chosen = self.wanted.chosen.as_ref() == Some(&track.video_id);
        let ink = Theme::current(cx).sheet_colors().content;
        MediaRow::new(
            ("spotify-suggestion", at),
            RowKind::Song,
            track.title.clone(),
        )
        .subtitle(track.artist_names())
        .artwork(picture(image.map(|image| image.url.as_str()), cx))
        .explicit(track.is_explicit)
        .when(chosen, |row| row.trailing(icon(Icon::Check, 24., ink)))
        .on_open(cx.listener(move |sheet, _, _, cx| {
            let songs = sheet.songs.clone();
            sheet.choose(songs.get(at), cx);
        }))
    }
}

impl Menu for Correct {
    fn dress(&self, sheet: Sheet, _: &App) -> Sheet {
        sheet.list(self.list.clone())
    }
}

impl Render for Correct {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let me = self.me;
        let songs = self.songs.clone();
        let rows: Vec<_> = songs
            .iter()
            .enumerate()
            .map(|(at, track)| self.song(at, track, cx))
            .collect();
        let line = || div().w_full().px(px(20.)).py(px(8.)).flex_shrink_0();
        let Wanted { title, artists, .. } = &self.wanted;
        div()
            .id("spotify-correct")
            .w_full()
            .min_h_0()
            .flex()
            .flex_col()
            .child(SheetTitle::new(
                t!(spotify_correct_title),
                move |_, _, cx| me.close(cx),
            ))
            .child(line().child(note(t!(spotify_correct_info, title, artists), cx)))
            .child(
                line().child(
                    SheetSearchField::new("spotify-correct-search", self.query.clone())
                        .on_change({
                            let sheet = cx.weak_entity();
                            move |text, _, cx| {
                                let _ = sheet.update(cx, |sheet, _| sheet.query = text);
                            }
                        })
                        .on_submit({
                            let sheet = cx.weak_entity();
                            move |_, cx| {
                                let _ = sheet.update(cx, |sheet, cx| sheet.search(cx));
                            }
                        }),
                ),
            )
            .children(
                self.work.is_some().then(|| {
                    line().child(Progress::linear("spotify-correct-progress", t!(loading)))
                }),
            )
            .children(
                self.trouble
                    .map(|trouble| line().child(note(trouble_text(trouble), cx))),
            )
            .child(
                div()
                    .id("spotify-suggestions")
                    .min_h_0()
                    .overflow_y_scroll()
                    .track_scroll(&self.list.scroll)
                    .children(rows)
                    .child(
                        SheetRow::new("spotify-none", Icon::Block, t!(spotify_not_on_youtube))
                            .on_click(cx.listener(|sheet, _, _, cx| sheet.choose(None, cx))),
                    ),
            )
            .child(end())
    }
}
