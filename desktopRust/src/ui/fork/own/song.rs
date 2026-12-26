/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What the menu of a song of the user's own offers, and the sheets behind it.

use crate::{
    api::{self, Client, Request, menu::Song},
    components::{
        button::{Button, ButtonKind},
        fork::own::{FactRow, SheetNote, Stars, TextRow, field_with},
        menu_parts::SheetTitle,
        sheet::SheetRow,
        states::{LoadingIndicator, request_message},
        text_field::OutlinedTextField,
    },
    icons::Icon,
    models::fork::own::{Playlist, SongInfo, SongMenu},
    t,
    theme::Theme,
    ui::{
        menus::{Me, Menu, client, end, post, show},
        session,
    },
};
use gpui_kit::*;

/// Keeps the song on this device, or takes it off again, in the place of a download.
pub(crate) fn keep_row(song: &Song, menu: SongMenu, cx: &App) -> Option<SheetRow> {
    if !menu.can_keep {
        return None;
    }
    let (key, title, cover) = (
        song.video_id.clone(),
        song.title.clone(),
        song.thumbnail.clone(),
    );
    let row = if menu.kept {
        SheetRow::new(
            "menu-own-keep",
            Icon::DownloadForOffline,
            t!(own_keep_remove),
        )
        .icon_color(Theme::current(cx).downloaded())
    } else {
        SheetRow::new(
            "menu-own-keep",
            Icon::DownloadForOfflineOutlined,
            t!(own_keep),
        )
    };
    Some(row.on_click(move |_, _, cx| {
        post(
            |client| {
                if menu.kept {
                    api::fork::own::unkeep(client, &key)
                } else {
                    api::fork::own::keep_song(client, &key, &title, cover.as_deref())
                }
            },
            cx,
            |_| {},
        )
    }))
}

/// `menu` is the sheet they stand in.
pub(in crate::ui) fn rows(song: &str, offers: SongMenu, menu: Me) -> Vec<SheetRow> {
    let mut rows = Vec::new();
    if offers.can_add {
        let song = song.to_owned();
        rows.push(
            SheetRow::new("menu-own-playlist", Icon::PlaylistAdd, t!(own_playlist_add))
                .on_click(move |_, _, cx| open_playlists(song.clone(), menu, cx)),
        );
    }
    if offers.has_info {
        let song = song.to_owned();
        rows.push(
            SheetRow::new("menu-own-info", Icon::Info, t!(own_info))
                .on_click(move |_, _, cx| open_info(song.clone(), cx)),
        );
    }
    rows
}

fn loading(id: &'static str) -> Div {
    div()
        .w_full()
        .p(px(24.))
        .flex()
        .justify_center()
        .child(LoadingIndicator::new(id))
}

/// What the source knows about a song. What it does not say is not shown.
struct InfoSheet {
    me: Me,
    song: String,
    info: Option<Result<SongInfo, SharedString>>,
    reading: Task<()>,
}

fn open_info(song: String, cx: &mut App) {
    show(cx, |me, cx| {
        let mut sheet = InfoSheet {
            me,
            song,
            info: None,
            reading: Task::ready(()),
        };
        sheet.read(cx);
        sheet
    });
}

impl InfoSheet {
    fn read(&mut self, cx: &mut Context<Self>) {
        self.info = None;
        cx.notify();
        let Some(client) = client(cx) else {
            return;
        };
        let info = api::fork::own::song_info(&client, &self.song);
        self.reading = cx.spawn(async move |this, cx| {
            let info = info.await;
            let _ = this.update(cx, |this, cx| {
                this.info = Some(info.map_err(|error| request_message(error).into()));
                cx.notify();
            });
        });
    }

    fn show_rating(&mut self, rating: Option<u32>, cx: &mut Context<Self>) {
        if let Some(Ok(info)) = &mut self.info {
            info.rating = rating;
        }
        cx.notify();
    }

    /// Shown at once, and taken back when the source does not take it.
    fn rate(&mut self, star: u32, cx: &mut Context<Self>) {
        let (Some(Ok(info)), Some(client)) = (&self.info, client(cx)) else {
            return;
        };
        let (before, stars) = (info.rating, info.pressed(star));
        self.show_rating(Some(stars), cx);
        let answer = api::fork::own::rate(&client, &self.song, stars);
        let this = cx.weak_entity();
        cx.spawn(async move |_, cx| {
            if let Err(error) = answer.await {
                cx.update(|cx| {
                    let _ = this.update(cx, |this, cx| this.show_rating(before, cx));
                    session::fail(error, cx);
                });
            }
        })
        .detach();
    }

    fn facts(&self, info: &SongInfo, cx: &mut Context<Self>) -> Div {
        let number = |value: Option<i64>| value.map(|value| value.to_string());
        let facts = [
            (t!(title), Some(info.title.clone())),
            (t!(artist), Some(info.artists.clone())),
            (t!(album), info.album.clone()),
            (t!(own_info_year), number(info.year.map(i64::from))),
            (t!(genre), Some(info.genres.clone())),
            (t!(own_info_plays), number(info.plays)),
            (t!(own_info_file), Some(info.file.clone())),
            (t!(own_info_source), Some(info.source.clone())),
        ];
        let known = facts.into_iter().filter_map(|(label, value)| {
            let value = value.filter(|value| !value.trim().is_empty())?;
            Some(FactRow::text(label, value))
        });
        let this = cx.weak_entity();
        div().children(known).children(info.rating.map(|rating| {
            FactRow::stars(
                t!(own_info_rating),
                Stars::new(rating, info.can_rate, move |star, _, cx| {
                    let _ = this.update(cx, |this, cx| this.rate(star, cx));
                }),
            )
        }))
    }
}

fn problem(
    text: SharedString,
    retry: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
) -> Div {
    div()
        .child(SheetNote::problem(text))
        .child(TextRow::new("own-retry", t!(retry), retry))
}

impl Menu for InfoSheet {}

impl Render for InfoSheet {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let me = self.me;
        div()
            .id("own-song-info")
            .child(SheetTitle::new(t!(own_info), move |_, _, cx| me.close(cx)))
            .child(match &self.info {
                None => loading("own-info-loading"),
                Some(Ok(info)) => self.facts(info, cx),
                Some(Err(error)) => {
                    problem(error.clone(), cx.listener(|this, _, _, cx| this.read(cx)))
                }
            })
            .child(end())
    }
}

/// The playlists on the song's own server, and a field for a new one that begins with this song.
struct PlaylistsSheet {
    me: Me,
    /// The song's menu, which goes with this sheet once the song is in a playlist.
    menu: Me,
    song: String,
    name: SharedString,
    playlists: Vec<Playlist>,
    problem: Option<SharedString>,
    /// A second press while the server still works would add the song twice.
    working: bool,
    reading: Task<()>,
}

fn open_playlists(song: String, menu: Me, cx: &mut App) {
    show(cx, |me, cx| {
        let mut sheet = PlaylistsSheet {
            me,
            menu,
            song,
            name: SharedString::default(),
            playlists: Vec::new(),
            problem: None,
            working: false,
            reading: Task::ready(()),
        };
        sheet.read(cx);
        sheet
    });
}

impl PlaylistsSheet {
    fn read(&mut self, cx: &mut Context<Self>) {
        let Some(client) = client(cx) else {
            return;
        };
        self.working = true;
        self.problem = None;
        cx.notify();
        let playlists = api::fork::own::playlists(&client, &self.song);
        self.reading = cx.spawn(async move |this, cx| {
            let playlists = playlists.await;
            let _ = this.update(cx, |this, cx| {
                this.working = false;
                match playlists {
                    Ok(playlists) => this.playlists = playlists,
                    Err(error) => this.problem = Some(request_message(error).into()),
                }
                cx.notify();
            });
        });
    }

    /// Goes on if the sheet is closed meanwhile.
    fn change<T: 'static>(
        &mut self,
        request: impl FnOnce(&Client, &str) -> Request<T>,
        said: fn(T) -> &'static str,
        cx: &mut Context<Self>,
    ) {
        if self.working {
            return;
        }
        let Some(client) = client(cx) else {
            return;
        };
        self.working = true;
        cx.notify();
        let (answer, this) = (request(&client, &self.song), cx.weak_entity());
        let (me, menu) = (self.me, self.menu);
        cx.spawn(async move |_, cx| {
            let answer = answer.await;
            cx.update(|cx| match answer {
                Ok(answer) => {
                    session::toast(said(answer), cx);
                    me.close(cx);
                    menu.close(cx);
                }
                Err(error) => {
                    session::fail(error, cx);
                    let _ = this.update(cx, |this, cx| {
                        this.working = false;
                        cx.notify();
                    });
                }
            });
        })
        .detach();
    }

    fn add(&mut self, playlist: &str, cx: &mut Context<Self>) {
        self.change(
            |client, song| api::fork::own::add_to_playlist(client, song, playlist),
            |answer| {
                if answer.added {
                    t!(added_to_playlist)
                } else {
                    t!(own_playlist_has_it)
                }
            },
            cx,
        );
    }

    fn create(&mut self, cx: &mut Context<Self>) {
        let name = self.name.trim().to_owned();
        if !name.is_empty() {
            self.change(
                |client, song| api::fork::own::create_playlist(client, song, &name),
                |()| t!(added_to_playlist),
                cx,
            );
        }
    }
}

impl Menu for PlaylistsSheet {}

impl Render for PlaylistsSheet {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let me = self.me;
        let (typed, entered) = (cx.weak_entity(), cx.weak_entity());
        let name =
            OutlinedTextField::new("own-playlist-name", self.name.clone(), t!(own_playlist_new))
                .fill_width()
                .on_change(move |name, _, cx| {
                    let _ = typed.update(cx, |this, cx| {
                        this.name = name;
                        cx.notify();
                    });
                })
                .on_submit(move |_, cx| {
                    let _ = entered.update(cx, |this, cx| this.create(cx));
                });
        let create = Button::new("own-playlist-create", t!(create))
            .kind(ButtonKind::Text)
            .disabled(self.working || self.name.trim().is_empty())
            .on_click(cx.listener(|this, _, _, cx| this.create(cx)));
        let playlists = self.playlists.iter().map(|playlist| {
            let key = playlist.key.clone();
            SheetRow::new(
                SharedString::from(format!("own-playlist-{key}")),
                Icon::PlaylistAdd,
                playlist.name.clone(),
            )
            .disabled(self.working)
            .on_click(cx.listener(move |this, _, _, cx| this.add(&key, cx)))
        });
        div()
            .id("own-playlists")
            .child(SheetTitle::new(t!(own_playlist_add), move |_, _, cx| {
                me.close(cx)
            }))
            .child(field_with(name, create, cx))
            .children(
                self.problem
                    .clone()
                    .map(|error| problem(error, cx.listener(|this, _, _, cx| this.read(cx)))),
            )
            .children(playlists)
            .children(self.working.then(|| loading("own-playlists-loading")))
            .child(end())
    }
}
