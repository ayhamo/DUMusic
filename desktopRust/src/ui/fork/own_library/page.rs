/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

//! An album, an artist, a playlist or a genre of the user's own.

use super::{AHEAD, album_row, api, play};
use crate::{
    api::{Client, Request, fork::own::unkeep},
    components::{
        collection::{CollectionHeader, Loading, PageBar, PlayCluster},
        dialog::{AlertDialog, DialogAction, LoadingDialog},
        fork::own_library::{Note, OrderRow, OrderScroll, OrderSheet},
        states::request_message,
    },
    icons::Icon,
    models::{
        collection::{DOWNLOADED, DOWNLOADING},
        fork::own_library::{OwnPage, PageKind, moved},
        search::Album,
        track::Track,
    },
    palette::Palette,
    t,
    ui::{
        fork::own,
        menus::{Act, SongMenu, post},
        nav,
        pages::collection::{self, Frame},
        session,
        song_row::RowOptions,
    },
};
use gpui_kit::*;
use std::rc::Rc;

pub(crate) struct OwnPageView {
    id: String,
    frame: Frame,
    /// Without its songs and albums, which are the next two.
    page: Option<OwnPage>,
    songs: Rc<Vec<Track>>,
    albums: Vec<Album>,
    problem: Option<SharedString>,
    loading: Option<Task<()>>,
    /// The one change or question that is on its way.
    working: Option<Task<()>>,
    deleting: bool,
    ordering: Option<Ordering>,
}

/// The songs while they are put in another order.
struct Ordering {
    open: bool,
    before: Rc<Vec<Track>>,
    songs: Rc<Vec<Track>>,
    /// What the sheet shows of `songs`.
    rows: Rc<Vec<OrderRow>>,
    scroll: OrderScroll,
}

/// Made when the order changes, not each time the page is drawn.
fn order_rows(songs: &[Track]) -> Rc<Vec<OrderRow>> {
    let row = |track: &Track| OrderRow {
        title: track.title.clone().into(),
        subtitle: Some(track.artist_names().into()),
    };
    Rc::new(songs.iter().map(row).collect())
}

fn ids(songs: &[Track]) -> Vec<&str> {
    songs.iter().map(|it| it.video_id.as_str()).collect()
}

impl OwnPageView {
    pub fn new(id: &str, cx: &mut Context<Self>) -> Self {
        session::on_ready(cx, Self::load);
        let mut page = Self {
            id: id.to_owned(),
            frame: Frame::new(cx),
            page: None,
            songs: Rc::default(),
            albums: Vec::new(),
            problem: None,
            loading: None,
            working: None,
            deleting: false,
            ordering: None,
        };
        page.load(cx);
        page
    }

    /// Reads the page from its start. What is on show stays until the answer is there.
    fn load(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        self.problem = None;
        cx.notify();
        let request = api::page(&client, &self.id);
        self.loading = Some(cx.spawn(async move |view, cx| {
            let answer = request.await;
            let _ = view.update(cx, |view, cx| {
                view.loading = None;
                match answer {
                    Ok(page) => view.show(page),
                    Err(error) if view.page.is_none() => view.fail(error),
                    Err(error) => session::fail(error, cx),
                }
                cx.notify();
            });
        }));
    }

    fn fail(&mut self, error: anyhow::Error) {
        self.problem = Some(request_message(error).into());
    }

    fn show(&mut self, mut page: OwnPage) {
        let before = self.rows();
        self.songs = Rc::new(std::mem::take(&mut page.songs));
        self.albums = std::mem::take(&mut page.albums);
        self.page = Some(page);
        self.frame.splice(0..before, self.rows());
    }

    /// The header, the songs, the albums and the end.
    fn rows(&self) -> usize {
        match self.page {
            Some(_) => self.songs.len() + self.albums.len() + 2,
            None => 0,
        }
    }

    fn more(&mut self, cx: &mut Context<Self>) {
        let next = self.page.as_ref().and_then(|page| page.next);
        // A change counts on the songs that were there when it was made.
        let free = self.loading.is_none() && self.working.is_none() && self.problem.is_none();
        let (Some(next), Some(client)) = (next.filter(|_| free), session::client(cx)) else {
            return;
        };
        let request = api::more(&client, &self.id, next);
        self.loading = Some(cx.spawn(async move |view, cx| {
            let answer = request.await;
            let _ = view.update(cx, |view, cx| {
                view.loading = None;
                match answer {
                    Ok(more) => {
                        let end = view.songs.len() + 1;
                        view.frame.splice(end..end, more.songs.len());
                        Rc::make_mut(&mut view.songs).extend(more.songs);
                        if let Some(page) = &mut view.page {
                            page.next = more.next;
                        }
                    }
                    Err(error) => view.fail(error),
                }
                cx.notify();
            });
        }));
    }

    fn retry(&mut self, cx: &mut Context<Self>) {
        self.problem = None;
        if self.page.is_none() {
            self.load(cx);
        } else {
            self.more(cx);
        }
        cx.notify();
    }

    fn title(&self) -> &str {
        self.page.as_ref().map_or("", |page| &page.title)
    }

    fn play(&self, index: usize, cx: &mut App) {
        let from = Some(self.id.clone());
        play(self.songs.to_vec(), index, self.title().into(), from, cx);
    }

    fn play_or_pause(&mut self, cx: &mut Context<Self>) {
        if collection::plays(&self.id, cx) {
            if let Some(client) = session::client(cx) {
                client.player("play-pause");
            }
        } else {
            self.play_all(false, cx);
        }
    }

    fn play_all(&mut self, shuffled: bool, cx: &mut Context<Self>) {
        self.work(
            |client, view| api::play_page(client, &view.id, shuffled),
            |_, answer, cx| {
                if let Err(error) = answer {
                    session::fail(error, cx);
                }
            },
            cx,
        );
    }

    fn start_radio(&mut self, cx: &mut Context<Self>) {
        self.work(
            |client, view| api::radio(client, &view.id),
            |_, answer, cx| match answer {
                Ok(radio) if !radio.started => session::toast(t!(own_no_radio), cx),
                Ok(_) => {}
                Err(error) => session::fail(error, cx),
            },
            cx,
        );
    }

    /// One thing at a time: what is pressed meanwhile is let go.
    fn work<T: 'static>(
        &mut self,
        ask: impl FnOnce(&Client, &Self) -> Request<T>,
        done: impl FnOnce(&mut Self, anyhow::Result<T>, &mut Context<Self>) + 'static,
        cx: &mut Context<Self>,
    ) {
        if self.working.is_some() {
            return;
        }
        let Some(client) = session::client(cx) else {
            return session::toast(t!(unavailable), cx);
        };
        let request = ask(&client, self);
        self.working = Some(cx.spawn(async move |view, cx| {
            let answer = request.await;
            let _ = view.update(cx, |view, cx| {
                view.working = None;
                done(view, answer, cx);
                cx.notify();
            });
        }));
        cx.notify();
    }

    /// The same for a change of the playlist. One that fails may have met another list than the one on show.
    fn change(
        &mut self,
        ask: impl FnOnce(&Client, &Self) -> Request<()>,
        done: impl FnOnce(&mut Self, &mut Context<Self>) + 'static,
        cx: &mut Context<Self>,
    ) {
        // More songs on their way would come after the wrong one.
        if self.working.is_none() {
            self.loading = None;
        }
        self.work(
            ask,
            move |view, answer, cx| match answer {
                Ok(()) => done(view, cx),
                Err(error) => {
                    session::fail(error, cx);
                    view.load(cx);
                }
            },
            cx,
        );
    }

    fn remove(&mut self, index: usize, cx: &mut Context<Self>) {
        self.change(
            |client, view| {
                let whole = view.page.as_ref().is_some_and(|page| page.next.is_none());
                api::remove(client, &view.id, &ids(&view.songs), whole, index)
            },
            move |view, _| {
                if index < view.songs.len() {
                    Rc::make_mut(&mut view.songs).remove(index);
                    view.frame.splice(index + 1..index + 2, 0);
                }
                if let Some(next) = view.page.as_mut().and_then(|page| page.next.as_mut()) {
                    next.offset -= 1;
                }
            },
            cx,
        );
    }

    fn start_ordering(&mut self, cx: &mut Context<Self>) {
        self.work(
            |client, view| api::songs(client, &view.id),
            |view, answer, cx| match answer {
                Ok(all) => {
                    let songs = Rc::new(all.songs);
                    view.ordering = Some(Ordering {
                        open: true,
                        before: songs.clone(),
                        rows: order_rows(&songs),
                        scroll: OrderScroll::new(songs.len()),
                        songs,
                    });
                }
                Err(error) => session::fail(error, cx),
            },
            cx,
        );
    }

    fn save_order(&mut self, cx: &mut Context<Self>) {
        let Some(ordering) = &mut self.ordering else {
            return;
        };
        ordering.open = false;
        cx.notify();
        let (before, songs) = (ordering.before.clone(), ordering.songs.clone());
        if before == songs {
            return;
        }
        self.change(
            move |client, view| api::reorder(client, &view.id, &ids(&before), &ids(&songs)),
            |view, cx| view.load(cx),
            cx,
        );
    }

    fn delete(&mut self, cx: &mut Context<Self>) {
        self.deleting = false;
        self.change(
            |client, view| api::delete(client, &view.id),
            |_, cx| nav::back(cx),
            cx,
        );
    }

    fn item(&mut self, index: usize, window: &mut Window, cx: &mut Context<Self>) -> AnyElement {
        let Some(page) = &self.page else {
            return Empty.into_any_element();
        };
        if index == 0 {
            return self.header(page, cx).into_any_element();
        }
        let place = index - 1;
        if page.next.is_some() && self.loading.is_none() && place + AHEAD >= self.songs.len() {
            let view = cx.weak_entity();
            cx.defer(move |cx| {
                let _ = view.update(cx, Self::more);
            });
        }
        if let Some(track) = self.songs.get(place) {
            let (view, removing) = (cx.weak_entity(), cx.weak_entity());
            let options = RowOptions {
                number: (page.kind == PageKind::Album).then_some(place),
                selection: Some(self.frame.selection.clone()),
                play: Some(Rc::new(move |_, cx| {
                    let _ = view.update(cx, |view, cx| view.play(place, cx));
                })),
                menu: SongMenu {
                    remove: page.editable.then(|| -> Act {
                        Rc::new(move |_, cx| {
                            let _ = removing.update(cx, |view, cx| view.remove(place, cx));
                        })
                    }),
                    ..SongMenu::default()
                },
                ..RowOptions::default()
            };
            let last = index == self.songs.len();
            return collection::row(track, place, last, self.frame.moving(), options, window, cx);
        }
        if let Some(album) = self.albums.get(place - self.songs.len()) {
            return album_row(("own-album", place).into(), album, cx).into_any_element();
        }
        self.end(cx)
    }

    fn end(&self, cx: &mut Context<Self>) -> AnyElement {
        if let Some(problem) = &self.problem {
            Note::new(problem.clone())
                .on_retry(cx.listener(|view, _, _, cx| view.retry(cx)))
                .into_any_element()
        } else if self.page.as_ref().is_some_and(|page| page.next.is_some()) {
            Loading {
                id: "own-page-more",
                footer: true,
            }
            .into_any_element()
        } else {
            collection::end_of_page().into_any_element()
        }
    }

    fn header(&self, page: &OwnPage, cx: &mut Context<Self>) -> CollectionHeader {
        let kept = own::kept(&page.id, cx);
        let mut cluster = PlayCluster::new(
            collection::plays(&self.id, cx),
            cx.listener(|view, _, _, cx| view.play_or_pause(cx)),
        )
        .on_shuffle(cx.listener(|view, _, _, cx| view.play_all(true, cx)));
        if kept.is_some() || page.can_keep {
            let (id, is_kept) = (page.id.clone(), kept.is_some());
            let state = match kept {
                None => 0,
                Some(false) => DOWNLOADING,
                Some(true) => DOWNLOADED,
            };
            cluster = cluster.download(state, move |_, _, cx| {
                let change = if is_kept { unkeep } else { api::keep };
                post(|client| change(client, &id), cx, |_| {});
            });
        }
        let cover = collection::picture(page.artwork.as_deref(), cx);
        let mut header = CollectionHeader::new(page.title.clone(), cover, cluster)
            .plain(page.subtitle.clone())
            .on_back(|_, _, cx| nav::back(cx));
        let empty = self.songs.is_empty() && self.albums.is_empty();
        if empty {
            header = header.nothing_to_play();
        }
        if page.has_radio && !empty {
            header = header.button(
                "own-radio",
                Icon::Sensors,
                t!(start_radio),
                cx.listener(|view, _, _, cx| view.start_radio(cx)),
            );
        }
        if page.editable {
            header = header
                .button(
                    "own-order",
                    Icon::DragHandle,
                    t!(own_playlist_order),
                    cx.listener(|view, _, _, cx| view.start_ordering(cx)),
                )
                .button(
                    "own-delete",
                    Icon::Delete,
                    t!(delete_playlist),
                    cx.listener(|view, _, _, cx| {
                        view.deleting = true;
                        cx.notify();
                    }),
                );
        }
        header
    }

    fn deletion(&self, page: &OwnPage, cx: &Context<Self>) -> AlertDialog {
        let answer = |delete: bool| {
            let view = cx.weak_entity();
            move |_: &mut Window, cx: &mut App| {
                let _ = view.update(cx, |view, cx| {
                    if delete {
                        view.delete(cx);
                    } else {
                        view.deleting = false;
                        cx.notify();
                    }
                });
            }
        };
        AlertDialog::new("own-delete-ask", t!(own_playlist_delete_ask, page.title))
            .open(self.deleting)
            .text(t!(own_playlist_delete_info, page.subtitle))
            .on_dismiss(answer(false))
            .action(DialogAction::new(t!(cancel), answer(false)))
            .action(DialogAction::new(t!(delete), answer(true)))
    }

    fn order_sheet(&self, ordering: &Ordering, cx: &Context<Self>) -> OrderSheet {
        let (moving, closing, saving) = (cx.weak_entity(), cx.weak_entity(), cx.weak_entity());
        OrderSheet::new(
            "own-order-sheet",
            t!(own_playlist_order),
            ordering.rows.clone(),
            ordering.scroll.clone(),
            move |from, to, _, cx| {
                let _ = moving.update(cx, |view, cx| {
                    if let Some(ordering) = &mut view.ordering {
                        ordering.songs = Rc::new(moved(&ordering.songs, from, to));
                        ordering.rows = order_rows(&ordering.songs);
                        cx.notify();
                    }
                });
            },
            move |_, cx| {
                let _ = closing.update(cx, |view, cx| {
                    if let Some(ordering) = &mut view.ordering {
                        ordering.open = false;
                        cx.notify();
                    }
                });
            },
        )
        .on_save(move |_, cx| {
            let _ = saving.update(cx, Self::save_order);
        })
        .open(ordering.open)
    }
}

impl Render for OwnPageView {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let cover = self.page.as_ref().and_then(|page| page.artwork.clone());
        let colour = self
            .frame
            .colour(cover.as_deref(), Palette::immersive, window, cx);
        let (mut body, mut bars) = (None, Vec::new());
        let bar = PageBar::new(self.title().to_owned(), |_, cx| nav::back(cx));
        if let Some(page) = &self.page {
            let picking = self.frame.selection.read(cx).is_active();
            let shown = self.frame.scrolled() && !picking;
            bars.push(self.frame.title_bar(colour, shown, bar));
            bars.push(self.frame.selection_bar(colour, self.songs.clone(), cx));
            bars.push(self.deletion(page, cx).into_any_element());
            if let Some(ordering) = &self.ordering {
                bars.push(self.order_sheet(ordering, cx).into_any_element());
            }
            let rows = list(self.frame.scroll.clone(), cx.processor(Self::item));
            body = Some(rows.size_full().into_any_element());
        } else if self.problem.is_some() {
            bars.push(self.frame.title_bar(colour, true, bar));
            let problem = div().size_full().flex().items_center().child(self.end(cx));
            body = Some(problem.into_any_element());
        }
        let busy = self.working.is_some();
        bars.push(LoadingDialog::new("own-page-busy", busy, t!(loading)).into_any_element());
        self.frame.draw(colour, body, bars, window, cx)
    }
}
