/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use super::{Wanted, correct, follow, note, page, trouble_text, words};
use crate::{
    api,
    artwork::{Artwork, Picture},
    components::{
        button::{Button, ButtonKind},
        icon_button::IconButton,
        media_row::{MediaRow, RowKind},
        progress::Progress,
        take_click,
        top_bar::TopBar,
    },
    effects,
    icons::Icon,
    models::fork::spotify::{Found, Opened, Row, Trouble},
    t,
    ui::{
        menus::{self, SongMenu},
        nav,
        pages::{BAR, end_of_page, picture, scrollbar, scrolled, waiting},
        session,
        song_row::{RowOptions, song_row},
        songs,
    },
};
use gpui_kit::{prelude::FluentBuilder as _, *};
use std::rc::Rc;

/// The bar's row and what stands over the songs.
const LEAD: usize = 2;

/// One list of Spotify, or a public one that a link leads to.
pub(crate) struct SpotifyList {
    id: String,
    name: String,
    link: bool,
    rows: Vec<Row>,
    /// What the last line said beside its rows.
    playable: usize,
    working: bool,
    trouble: Option<Trouble>,
    complete: bool,
    list: ListState,
    /// The page's line to the server, on which corrections come too.
    following: Option<Task<()>>,
}

impl SpotifyList {
    pub(crate) fn new(id: String, name: String, link: bool, cx: &mut Context<Self>) -> Self {
        session::on_ready(cx, Self::load);
        nav::on_shown(cx, |page: &mut Self, cx| {
            if page.following.is_none() {
                page.load(cx);
            }
        });
        let mut page = Self {
            id,
            name,
            link,
            rows: Vec::new(),
            playable: 0,
            working: true,
            trouble: None,
            complete: true,
            list: ListState::new(LEAD + 1, ListAlignment::Top, px(300.)),
            following: None,
        };
        page.load(cx);
        page
    }

    fn load(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        self.working = true;
        self.trouble = None;
        let lines = api::fork::spotify::list(&client, &self.id, self.link);
        self.following = Some(follow(lines, cx, Self::put));
        cx.notify();
    }

    fn put(&mut self, line: Option<Opened>, cx: &mut Context<Self>) {
        match line {
            Some(line) => {
                let before = self.rows.len();
                self.playable = line.playable;
                self.working = line.working;
                self.trouble = line.trouble;
                self.complete = line.complete;
                take(&mut self.rows, line);
                let after = self.rows.len();
                if after != before {
                    let kept = before.min(after);
                    self.list.splice(LEAD + kept..LEAD + before, after - kept);
                }
            }
            None => {
                self.following = None;
                if std::mem::take(&mut self.working) {
                    self.trouble = Some(Trouble::Other);
                }
            }
        }
        cx.notify();
    }

    fn play(&self, from: Option<&str>, shuffle: bool, cx: &mut App) {
        if let Some(client) = session::client(cx) {
            api::fork::spotify::play(&client, &self.id, &self.name, from, shuffle);
        }
    }

    fn item(&mut self, index: usize, window: &mut Window, cx: &mut Context<Self>) -> AnyElement {
        match index {
            0 => div().h(px(BAR)).into_any_element(),
            1 => self.lead(cx),
            _ => match self.rows.get(index - LEAD) {
                Some(row) => self.row(index - LEAD, row, window, cx),
                None => end_of_page().into_any_element(),
            },
        }
    }

    /// How the loading goes, and what there is to know about the songs.
    fn lead(&self, cx: &mut Context<Self>) -> AnyElement {
        let line = || div().w_full().px(px(23.)).py(px(6.));
        div()
            .w_full()
            .when(self.working, |el| {
                el.child(line().child(Progress::linear("spotify-list-progress", t!(loading))))
            })
            .when_some(self.trouble, |el, trouble| {
                el.child(
                    line()
                        .flex()
                        .items_center()
                        .gap(px(8.))
                        .child(
                            div()
                                .flex_1()
                                .min_w_0()
                                .child(note(trouble_text(trouble), cx)),
                        )
                        .child(
                            Button::new("spotify-list-retry", t!(retry))
                                .kind(ButtonKind::Text)
                                .on_click(cx.listener(|page, _, _, cx| page.load(cx))),
                        ),
                )
            })
            .when(!self.complete, |el| {
                el.child(line().child(note(t!(link_list_cut, self.rows.len()), cx)))
            })
            .child(line().child(note(t!(spotify_list_hint), cx)))
            .into_any_element()
    }

    fn row(&self, at: usize, row: &Row, window: &mut Window, cx: &mut Context<Self>) -> AnyElement {
        let correct = row.key.clone().map(|key| {
            let (title, artists) = (row.shown.title.clone(), row.artists.clone());
            let chosen = row.track.as_ref().map(|track| track.video_id.clone());
            Rc::new(move |cx: &mut App| {
                let wanted = Wanted {
                    key: key.clone(),
                    title: title.clone(),
                    artists: artists.clone(),
                    chosen: chosen.clone(),
                };
                correct::open(wanted, cx);
            })
        });
        let id = ("spotify-song", at);
        let mut face = match &row.track {
            Some(track) => {
                let (page, from) = (cx.weak_entity(), track.video_id.clone());
                let options = RowOptions {
                    play: Some(Rc::new(move |_, cx| {
                        let _ = page.update(cx, |page, cx| page.play(Some(&from), false, cx));
                    })),
                    ..RowOptions::default()
                };
                let (queued, about) = (track.clone(), track.clone());
                // It is drawn as Spotify names it. What goes on from here is the song that plays.
                song_row(id, &row.shown, options, window, cx)
                    .on_swipe(songs::plays_next(cx), move |_, cx| {
                        songs::add_to_queue(vec![queued.clone()], cx);
                    })
                    .on_menu(move |_, window, cx| {
                        menus::song(&about, SongMenu::default(), window, cx);
                    })
            }
            None => MediaRow::new(id, RowKind::Song, row.shown.title.clone())
                .subtitle(row.shown.artist_names())
                .artwork(cover(row, cx)),
        };
        if let Some(correct) = correct {
            if row.track.is_none() {
                let correct = correct.clone();
                face = face.on_open(move |_, _, cx| correct(cx));
            }
            let label = match row.found {
                Found::Guess => Some(t!(spotify_check_match)),
                Found::Missing => Some(t!(spotify_find_match)),
                Found::Looking | Found::Sure => None,
            };
            if let Some(label) = label {
                let correct = correct.clone();
                face = face.trailing(
                    Button::new(("spotify-match", at), label)
                        .kind(ButtonKind::Text)
                        .on_click(move |_, _, cx| {
                            take_click(cx);
                            correct(cx);
                        }),
                );
            }
            face = face.on_hold(move |_, _, cx| correct(cx));
        }
        effects::group_opacity(face, if row.track.is_some() { 1. } else { 0.55 }).into_any_element()
    }
}

fn cover(row: &Row, cx: &App) -> Picture {
    let images = row.shown.thumbnails.as_ref();
    let image = images.and_then(|images| images.last());
    picture(image.map(|image| image.url.as_str()), cx)
}

/// Puts the rows of a line in their places. A list that is only starting to load leaves those from before.
fn take(rows: &mut Vec<Row>, line: Opened) {
    if line.count == 0 && line.working {
        return;
    }
    for row in line.rows {
        match rows.get_mut(row.at) {
            Some(old) => *old = row,
            None => rows.push(row),
        }
    }
    rows.truncate(line.count);
}

impl Render for SpotifyList {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        Artwork::begin(&session::artwork(cx), window, cx);
        let empty = self.rows.is_empty();
        let body = match self.trouble {
            _ if !empty => div()
                .size_full()
                .relative()
                .child(list(self.list.clone(), cx.processor(Self::item)).size_full())
                .child(scrollbar("spotify-list-scrollbar", BAR, &self.list))
                .into_any_element(),
            Some(trouble) => words(
                trouble_text(trouble),
                Some(Box::new(cx.listener(|page, _, _, cx| page.load(cx)))),
                cx,
            ),
            None if self.working => waiting("spotify-list-loading", cx),
            None => words(t!(spotify_no_songs), None, cx),
        };
        let mut bar = TopBar::new("spotify-list-bar", self.name.clone());
        if !empty {
            bar = bar.subtitle(t!(spotify_list_count, self.playable, self.rows.len()));
        }
        if self.playable > 0 {
            bar = bar
                .action(
                    IconButton::new("spotify-play", Icon::PlayArrow, t!(play))
                        .on_click(cx.listener(|page, _, _, cx| page.play(None, false, cx))),
                )
                .action(
                    IconButton::new("spotify-shuffle", Icon::Shuffle, t!(shuffle))
                        .on_click(cx.listener(|page, _, _, cx| page.play(None, true, cx))),
                );
        }
        let offset = if empty { px(0.) } else { scrolled(&self.list) };
        page("spotify-list", bar, offset, body, cx)
    }
}

#[cfg(test)]
mod tests {
    use super::{Opened, Row, take};
    use serde_json::json;

    fn line(count: usize, working: bool, rows: &[(usize, &str)]) -> Opened {
        let rows: Vec<_> = rows
            .iter()
            .map(|(at, title)| {
                json!({
                    "at": at, "artists": "", "found": "Looking", "key": null, "track": null,
                    "shown": { "videoId": "", "title": title, "artists": [], "album": null, "duration": null,
                        "durationSeconds": null, "isAvailable": true, "isExplicit": false, "likeStatus": null,
                        "thumbnails": null, "videoType": null, "category": null, "feedbackTokens": null,
                        "resultType": null, "year": "" }
                })
            })
            .collect();
        serde_json::from_value(json!({
            "count": count, "playable": 0, "working": working, "trouble": null, "complete": true, "rows": rows
        }))
        .unwrap()
    }

    fn titles(rows: &[Row]) -> Vec<&str> {
        rows.iter().map(|row| row.shown.title.as_str()).collect()
    }

    #[test]
    fn a_line_changes_only_the_rows_it_names() {
        let mut rows = Vec::new();
        take(&mut rows, line(2, true, &[(0, "a"), (1, "b")]));
        take(&mut rows, line(3, true, &[(1, "B"), (2, "c")]));
        assert_eq!(titles(&rows), ["a", "B", "c"]);
        // Loaded anew, the songs stay until there are others.
        take(&mut rows, line(0, true, &[]));
        assert_eq!(rows.len(), 3);
        take(&mut rows, line(1, false, &[(0, "x")]));
        assert_eq!(titles(&rows), ["x"]);
        take(&mut rows, line(0, false, &[]));
        assert!(rows.is_empty());
    }
}
