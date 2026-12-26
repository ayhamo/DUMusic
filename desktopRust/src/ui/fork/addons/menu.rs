/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The add-ons' rows in the menu of the song playing: its quality, where it comes from, and a file of it.

use super::{Book, book, change, source};
use crate::{
    api::{fork::addons as api, menu::Song},
    components::sheet::SheetRow,
    icons::Icon,
    models::fork::addons::{SavingSong, YOUTUBE},
    t,
    ui::{menus::Me, player, session},
};
use gpui_kit::*;
use std::rc::Rc;

pub(in crate::ui) struct MenuRows {
    me: Me,
    song: Song,
    book: Entity<Book>,
    _seen: [Subscription; 2],
}

impl MenuRows {
    pub(in crate::ui) fn new(me: Me, song: Song, cx: &mut App) -> Entity<Self> {
        let book = book(cx);
        cx.new(|cx| Self {
            me,
            song,
            _seen: [
                cx.observe(&book, |_, _, cx| cx.notify()),
                cx.observe(&session::playing(cx), |_, _, cx| cx.notify()),
            ],
            book,
        })
    }

    fn save(&self, cx: &mut App) {
        let song = &self.song;
        let saving = &self.book.read(cx).saving;
        if saving.working() {
            // Another song's is not stopped from here.
            if saving.of(&song.video_id).is_some() {
                change(api::cancel_save, cx);
            }
            return;
        }
        let track = player::state(cx).read(cx).track();
        let track = track.filter(|track| track.video_id == song.video_id);
        let lyrics = player::lyrics_state(cx);
        let shown = lyrics.read(cx).shown();
        let shown = shown.filter(|shown| shown.id == song.video_id);
        let song = api::Song {
            video_id: song.video_id.clone(),
            title: song.title.clone(),
            artists: song.artists.iter().map(|it| it.name.clone()).collect(),
            album: song.album.as_ref().map(|album| album.name.clone()),
            seconds: track.and_then(|track| track.duration_seconds),
            cover: song.thumbnail.clone(),
            lyrics: shown.map(|shown| shown.lyrics.clone()),
        };
        change(|client| api::save(client, &song), cx);
    }
}

impl Render for MenuRows {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let me = self.me;
        let id = self.song.video_id.clone();
        let playing = session::playing(cx);
        let player = playing.read(cx).player.as_ref();
        let now = player
            .and_then(|player| player.addon.clone())
            .filter(|now| now.video_id == id && now.changeable);
        let saving = &self.book.read(cx).saving;
        let save = saving
            .of(&id)
            .map_or_else(|| t!(addons_save).to_owned(), SavingSong::text);
        let offered = saving.offered;
        div().children(now.map(|now| {
            div()
                .children((!now.looking).then(|| {
                    SheetRow::new("menu-upgrade", Icon::Refresh, t!(addons_upgrade)).on_click(
                        move |_, _, cx| {
                            change(api::upgrade, cx);
                            me.close(cx);
                        },
                    )
                }))
                .children((now.from_addon || now.looking).then(|| {
                    SheetRow::new("menu-use-youtube", Icon::Headphones, t!(addons_use_youtube))
                        .on_click(move |_, _, cx| {
                            change(|client| api::choose(client, Some(YOUTUBE)), cx);
                            me.close(cx);
                        })
                }))
                .child(
                    SheetRow::new("menu-song-source", Icon::Tune, t!(addons_song_source)).on_click(
                        move |_, _, cx| {
                            let id = id.clone();
                            me.close_then(Rc::new(move |_, cx| source::open(id.clone(), cx)), cx);
                        },
                    ),
                )
                .children(offered.then(|| {
                    SheetRow::new("menu-save-lossless", Icon::Download, save)
                        .on_click(cx.listener(|rows, _, _, cx| rows.save(cx)))
                }))
        }))
    }
}
