/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

//! Everything in the user's own sources, a list at a time, and the row that leads there from the library.

use super::{AHEAD, api, label, opens, play, row};
use crate::{
    artwork::Artwork,
    components::{
        Anchor,
        chip::Chip,
        fork::own_library::{GenreRow, LibraryEntry, Note},
        icon_button::IconButton,
        kept::{Keep, Stood, kept},
        menu::{Menu, MenuItem},
        states::{LoadingIndicator, request_message},
        strip::{Strip, StripScroll},
        top_bar::TopBar,
    },
    icons::Icon,
    models::{
        fork::own_library::{Item, List, Next, Order, Source, Sources, append},
        track::Track,
    },
    t,
    ui::{
        fork::{Page, on_change},
        menus::Act,
        nav::{self, Route},
        pages::{collection::end_of_page, scrollbar, waiting},
        session,
    },
};
use gpui_kit::{base::TestSupportExt as _, *};
use std::rc::Rc;

/// The row of the library that opens the user's own. It isn't there without a source.
pub(crate) struct LibraryRow {
    names: String,
    reading: Option<Task<()>>,
}

impl LibraryRow {
    pub fn new(cx: &mut Context<Self>) -> Self {
        session::on_ready(cx, Self::read);
        on_change("own-library", cx, Self::read);
        let mut row = Self {
            names: String::new(),
            reading: None,
        };
        row.read(cx);
        row
    }

    fn read(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let request = api::sources(&client);
        self.reading = Some(cx.spawn(async move |row, cx| {
            if let Ok(sources) = request.await {
                let _ = row.update(cx, |row, cx| {
                    let names = sources.names();
                    if row.names != names {
                        row.names = names;
                        cx.notify();
                    }
                });
            }
        }));
    }
}

impl Render for LibraryRow {
    fn render(&mut self, _: &mut Window, _: &mut Context<Self>) -> impl IntoElement {
        let entry = (!self.names.is_empty()).then(|| {
            LibraryEntry::new(self.names.clone(), |_, _, cx| {
                nav::open(Route::Fork(Page::OwnLibrary), cx)
            })
        });
        div().w_full().children(entry)
    }
}

pub(crate) struct OwnLibraryPage {
    sources: Option<Sources>,
    /// The id of the source on show.
    source: String,
    list: List,
    /// For each list the source's own order until one is picked.
    orders: [Option<Order>; List::COUNT],
    items: Vec<Item>,
    next: Option<Next>,
    /// The next answer takes the place of what is on show, which stands for older music.
    anew: bool,
    problem: Option<SharedString>,
    scroll: ListState,
    stood: Stood,
    moving: bool,
    source_chips: StripScroll,
    list_chips: StripScroll,
    sort: Anchor,
    sorting: bool,
    reading: Option<Task<()>>,
    loading: Option<Task<()>>,
}

impl OwnLibraryPage {
    pub fn new(cx: &mut Context<Self>) -> Self {
        session::on_ready(cx, Self::read);
        on_change("own-library", cx, Self::read);
        let mut page = Self {
            sources: None,
            source: String::new(),
            list: List::Songs,
            orders: Default::default(),
            items: Vec::new(),
            next: None,
            anew: false,
            problem: None,
            scroll: ListState::new(1, ListAlignment::Top, px(200.)),
            stood: Stood::default(),
            moving: false,
            source_chips: StripScroll::default(),
            list_chips: StripScroll::default(),
            sort: Anchor::default(),
            sorting: false,
            reading: None,
            loading: None,
        };
        page.read(cx);
        page
    }

    fn shown(&self) -> Option<&Source> {
        let sources = &self.sources.as_ref()?.sources;
        sources.iter().find(|it| it.id == self.source)
    }

    /// Asks which sources there are, and for the list again if there is other music in them.
    fn read(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let request = api::sources(&client);
        self.reading = Some(cx.spawn(async move |page, cx| {
            let answer = request.await;
            let _ = page.update(cx, |page, cx| {
                page.reading = None;
                match answer {
                    Ok(sources) => page.take(sources, cx),
                    Err(error) => page.problem = Some(request_message(error).into()),
                }
                cx.notify();
            });
        }));
    }

    fn take(&mut self, sources: Sources, cx: &mut Context<Self>) {
        let state = |page: &Self| page.shown().map(|it| (it.needs_login, it.lists.clone()));
        let before = (self.sources.as_ref().map(|it| it.version), state(self));
        let version = sources.version;
        let first = sources.sources.first().map(|it| it.id.clone());
        self.sources = Some(sources);
        if self.shown().is_none() {
            self.pick_source(first.unwrap_or_default(), cx);
        } else if before != (Some(version), state(self)) {
            let list = self.shown().map_or(self.list, |it| it.list(self.list));
            if list == self.list {
                self.load(true, cx);
            } else {
                self.pick_list(list, cx);
            }
        }
    }

    fn pick_source(&mut self, id: String, cx: &mut Context<Self>) {
        self.source = id;
        self.orders = Default::default();
        if let Some(source) = self.shown() {
            self.list = source.list(self.list);
        }
        self.start(cx);
    }

    fn pick_list(&mut self, list: List, cx: &mut Context<Self>) {
        if self.list != list {
            self.list = list;
            self.start(cx);
        }
    }

    /// Shows another list from its top.
    fn start(&mut self, cx: &mut Context<Self>) {
        self.clear();
        self.load(true, cx);
    }

    fn order(&self) -> Option<Order> {
        self.orders[self.list as usize]
    }

    fn sort_by(&mut self, order: Order, cx: &mut Context<Self>) {
        self.orders[self.list as usize] = Some(order);
        self.start(cx);
    }

    fn clear(&mut self) {
        self.items.clear();
        self.next = None;
        self.scroll.reset(1);
    }

    /// Asks for the list from its start, or for what comes next. The same list with other music in it is read as far as it
    /// was scrolled to, in the usual parts: a longer one could be cut short by its source.
    fn load(&mut self, anew: bool, cx: &mut Context<Self>) {
        self.loading = None;
        self.problem = None;
        self.anew = anew;
        cx.notify();
        let part = if anew {
            Next::FIRST
        } else if let Some(next) = self.next {
            next
        } else {
            return;
        };
        let readable = self.shown().is_some_and(|it| !it.lists.is_empty());
        let Some(client) = session::client(cx).filter(|_| readable) else {
            return self.clear();
        };
        let wanted = if anew {
            self.scroll.logical_scroll_top().item_ix + Next::FIRST.limit as usize
        } else {
            0
        };
        let (source, list, order) = (self.source.clone(), self.list, self.order());
        let request = api::list(&client, &source, list, order, part);
        self.loading = Some(cx.spawn(async move |page, cx| {
            let mut answer = request.await;
            while let Ok(read) = &mut answer
                && read.items.len() + read.genres.len() < wanted
                && let Some(next) = read.next
            {
                match api::list(&client, &source, list, order, next).await {
                    Ok(part) => {
                        read.next = part.next;
                        if part.items.is_empty() && part.genres.is_empty() {
                            break;
                        }
                        read.items.extend(part.items);
                        read.genres.extend(part.genres);
                    }
                    Err(error) => answer = Err(error),
                }
            }
            let _ = page.update(cx, |page, cx| {
                page.loading = None;
                match answer {
                    Ok(part) => {
                        // The same list with other music in it stays where the user has scrolled to.
                        let top = page.anew.then(|| page.scroll.logical_scroll_top());
                        if page.anew {
                            page.clear();
                        }
                        page.next = part.next;
                        let before = page.items.len();
                        append(&mut page.items, part);
                        page.scroll
                            .splice(before..before, page.items.len() - before);
                        if let Some(top) = top {
                            page.scroll.scroll_to(top);
                        }
                    }
                    Err(error) => page.problem = Some(request_message(error).into()),
                }
                cx.notify();
            });
        }));
    }

    fn more(&mut self, cx: &mut Context<Self>) {
        if self.loading.is_none() && self.problem.is_none() && self.next.is_some() {
            self.load(false, cx);
        }
    }

    fn retry(&mut self, cx: &mut Context<Self>) {
        if self.sources.is_none() {
            self.problem = None;
            self.read(cx);
        } else {
            self.load(self.anew, cx);
        }
    }

    /// Plays the songs of the list from the one at `index` on.
    fn play(&self, index: usize, cx: &mut App) {
        let track = |item: &Item| -> Option<Track> {
            match item {
                Item::Found(found) => found.track().cloned(),
                Item::Genre(_) => None,
            }
        };
        let tracks: Vec<_> = self.items.iter().filter_map(track).collect();
        let name = self.shown().map(|it| it.name.clone()).unwrap_or_default();
        if index < tracks.len() {
            play(tracks, index, name, None, cx);
        }
    }

    fn item(&mut self, index: usize, window: &mut Window, cx: &mut Context<Self>) -> AnyElement {
        if index + AHEAD >= self.items.len() && self.loading.is_none() && self.next.is_some() {
            let page = cx.weak_entity();
            cx.defer(move |cx| {
                let _ = page.update(cx, Self::more);
            });
        }
        let Some(item) = self.items.get(index).cloned() else {
            return self.end(cx);
        };
        let artwork = session::artwork(cx);
        let keep = Keep {
            artwork: &artwork,
            width: None,
            moving: self.moving,
        };
        let page = cx.weak_entity();
        let made_from = item.clone();
        kept(
            ("own-kept", index),
            keep,
            made_from,
            window,
            cx,
            move |window, cx| {
                let id = ElementId::from(("own-row", index));
                let shown = match &item {
                    Item::Genre(genre) => {
                        GenreRow::new(id, genre.name.clone(), opens(&genre.id)).into_any_element()
                    }
                    Item::Found(found) => {
                        let page = page.clone();
                        let play = move || -> Act {
                            Rc::new(move |_, cx| {
                                let _ = page.update(cx, |page, cx| page.play(index, cx));
                            })
                        };
                        row(id, found, play, window, cx).into_any_element()
                    }
                };
                // Another list puts something else in this place, which a press begun here must not open.
                div()
                    .id(SharedString::from(item.key().to_owned()))
                    .w_full()
                    .child(shown)
                    .into_any_element()
            },
        )
    }

    /// What stands under the rows, or in their place.
    fn end(&self, cx: &mut Context<Self>) -> AnyElement {
        let source = self.shown();
        if let Some(problem) = &self.problem {
            return Note::new(problem.clone())
                .on_retry(cx.listener(|page, _, _, cx| page.retry(cx)))
                .into_any_element();
        }
        if source.is_some_and(|it| it.needs_login) {
            return Note::new(t!(own_sign_in_again)).into_any_element();
        }
        if self.loading.is_some() || self.next.is_some() {
            return div()
                .w_full()
                .p(px(24.))
                .flex()
                .justify_center()
                .child(LoadingIndicator::new("own-library-loading"))
                .into_any_element();
        }
        if self.items.is_empty() {
            return Note::new(if source.is_some_and(|it| it.scanning) {
                t!(own_listing)
            } else {
                t!(no_results_found)
            })
            .into_any_element();
        }
        end_of_page().into_any_element()
    }

    fn chips(&self, cx: &mut Context<Self>) -> Div {
        let sources = self.sources.as_ref().map_or(&[][..], |it| &it.sources);
        let strip = |id: &'static str, chips: Vec<Chip>, scroll: &StripScroll| {
            div().w_full().pb(px(8.)).child(Strip::new(
                id,
                div().px(px(16.)).gap(px(8.)).children(chips),
                scroll.clone(),
            ))
        };
        let of_sources: Vec<_> = sources
            .iter()
            .enumerate()
            .map(|(index, source)| {
                let id = source.id.clone();
                Chip::new(("own-source", index), source.name.clone())
                    .selected(source.id == self.source)
                    .on_click(cx.listener(move |page, _, _, cx| {
                        if page.source != id {
                            page.pick_source(id.clone(), cx);
                        }
                    }))
            })
            .collect();
        let lists = self.shown().map(|it| it.lists.clone()).unwrap_or_default();
        let of_lists: Vec<_> = lists
            .into_iter()
            .map(|list| {
                Chip::new(("own-list", list as usize), name(list))
                    .selected(list == self.list)
                    .on_click(cx.listener(move |page, _, _, cx| page.pick_list(list, cx)))
            })
            .collect();
        div()
            .w_full()
            .children(
                (of_sources.len() > 1)
                    .then(|| strip("own-sources", of_sources, &self.source_chips)),
            )
            .children(
                (!of_lists.is_empty()).then(|| strip("own-lists", of_lists, &self.list_chips)),
            )
    }

    fn sort_button(&self, cx: &mut Context<Self>) -> Option<Div> {
        let orders = self.shown()?.orders(self.list);
        let first = orders.first()?;
        let picked = self.order().unwrap_or(*first);
        let page = cx.weak_entity();
        let closing = page.clone();
        let mut menu = Menu::new("own-sort-menu", self.sort.clone())
            .open(self.sorting)
            .on_dismiss(move |_, cx| {
                let _ = closing.update(cx, |page, cx| {
                    page.sorting = false;
                    cx.notify();
                });
            });
        for order in orders.iter().copied() {
            let page = page.clone();
            let item = MenuItem::new(label(order), move |_, cx| {
                let _ = page.update(cx, |page, cx| page.sort_by(order, cx));
            });
            menu = menu.item(item.picked(order == picked));
        }
        let button = IconButton::new("own-sort", Icon::Sort, t!(sort_by)).on_click(cx.listener(
            |page, _, _, cx| {
                page.sorting = !page.sorting;
                cx.notify();
            },
        ));
        Some(
            div()
                .relative()
                .child(self.sort.measure())
                .child(button)
                .child(menu),
        )
    }
}

fn name(list: List) -> &'static str {
    match list {
        List::Songs => t!(songs),
        List::Albums => t!(albums),
        List::Artists => t!(artists),
        List::Playlists => t!(playlists),
        List::Genres => t!(genres),
        List::Radio => t!(radio),
    }
}

impl Render for OwnLibraryPage {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        Artwork::begin(&session::artwork(cx), window, cx);
        self.moving = self.stood.moved(&self.scroll);
        let mut bar = TopBar::new("own-library-bar", t!(own_music))
            .marquee()
            .back(|_, _, cx| nav::back(cx));
        if let Some(sort) = self.sort_button(cx) {
            bar = bar.action(sort);
        }
        let body = if self.sources.is_none() && self.problem.is_none() {
            waiting("own-library-waiting", cx)
        } else {
            let rows = list(self.scroll.clone(), cx.processor(Self::item));
            rows.size_full().into_any_element()
        };
        div()
            .id("own-library-page")
            .test_support()
            .size_full()
            .flex()
            .flex_col()
            .child(div().w_full().flex_shrink_0().child(bar))
            .child(self.chips(cx).flex_shrink_0())
            .child(
                div()
                    .flex_1()
                    .min_h_0()
                    .w_full()
                    .relative()
                    .child(body)
                    .child(scrollbar("own-library-scrollbar", 0., &self.scroll)),
            )
    }
}
