/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

//! What Home has beside YouTube Music's shelves, and the order it all comes in.

use super::{api, label, opens};
use crate::{
    artwork::Artwork,
    components::{
        fork::own_library::{OrderRow, OrderScroll, OrderSheet},
        media_card::{CardKind, MediaCard},
        section_header::SectionHeader,
        setting::SettingItem,
        strip::{Snap, Strip, StripScroll},
    },
    models::fork::own_library::{HomePart, SPOTIFY, Shelf, YOUTUBE, moved, side},
    t,
    ui::{
        fork::on_change,
        pages::{
            picture,
            settings::{Rows, SettingsPage},
        },
        session,
    },
};
use gpui_kit::*;
use std::rc::Rc;

struct ShelfRow {
    shelf: Shelf,
    scroll: StripScroll,
    card_edges: Rc<[f32]>,
}

/// Read once and kept, so that Home opened again has its shelves at once.
pub(crate) struct HomeState {
    /// None until it is known, so that nothing jumps on Home.
    parts: Option<Vec<HomePart>>,
    shelves: Vec<ShelfRow>,
    /// Goes up with every change of what stands on Home.
    pub revision: usize,
    sorting: bool,
    scroll: OrderScroll,
    reading_parts: Option<Task<()>>,
    reading_shelves: Option<Task<()>>,
    saving: Option<Task<()>>,
}

struct Kept(Entity<HomeState>);
impl Global for Kept {}

pub(crate) fn home_state(cx: &mut App) -> Entity<HomeState> {
    if let Some(kept) = cx.try_global::<Kept>() {
        return kept.0.clone();
    }
    let state = cx.new(HomeState::new);
    cx.set_global(Kept(state.clone()));
    state
}

impl HomeState {
    fn new(cx: &mut Context<Self>) -> Self {
        session::on_ready(cx, Self::read);
        on_change("home-order", cx, Self::read_parts);
        on_change("own-songs", cx, Self::read_shelves);
        let mut state = Self {
            parts: None,
            shelves: Vec::new(),
            revision: 0,
            sorting: false,
            scroll: OrderScroll::new(0),
            reading_parts: None,
            reading_shelves: None,
            saving: None,
        };
        state.read(cx);
        state
    }

    fn read(&mut self, cx: &mut Context<Self>) {
        self.read_parts(cx);
        self.read_shelves(cx);
    }

    fn read_parts(&mut self, cx: &mut Context<Self>) {
        // An order on its way there is read once it has arrived.
        let Some(client) = session::client(cx).filter(|_| self.saving.is_none()) else {
            return;
        };
        let request = api::home_order(&client);
        self.reading_parts = Some(cx.spawn(async move |state, cx| {
            if let Ok(parts) = request.await {
                let _ = state.update(cx, |state, cx| {
                    if state.parts.as_ref() != Some(&parts) {
                        state.parts = Some(parts);
                        state.changed(cx);
                    }
                });
            }
        }));
    }

    fn read_shelves(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let request = api::shelves(&client);
        self.reading_shelves = Some(cx.spawn(async move |state, cx| {
            if let Ok(shelves) = request.await {
                let _ = state.update(cx, |state, cx| state.take(shelves, cx));
            }
        }));
    }

    fn take(&mut self, shelves: Vec<Shelf>, cx: &mut Context<Self>) {
        if self.shelves.iter().map(|it| &it.shelf).eq(&shelves) {
            return;
        }
        let card = CardKind::Collection.slot_width();
        let rows = shelves.into_iter().map(|shelf| {
            let same =
                |it: &&ShelfRow| (&it.shelf.source, it.shelf.order) == (&shelf.source, shelf.order);
            let before = self.shelves.iter().find(same);
            ShelfRow {
                scroll: before.map(|it| it.scroll.clone()).unwrap_or_default(),
                card_edges: (0..=shelf.albums.len())
                    .map(|at| at as f32 * card)
                    .collect(),
                shelf,
            }
        });
        self.shelves = rows.collect();
        self.changed(cx);
    }

    fn changed(&mut self, cx: &mut Context<Self>) {
        self.revision += 1;
        cx.notify();
    }

    /// The parts that are on Home, in their order.
    fn shown(&self) -> Vec<HomePart> {
        let parts = self.parts.iter().flatten();
        parts.filter(|it| it.shown).cloned().collect()
    }

    fn sort(&mut self, open: bool, cx: &mut Context<Self>) {
        self.sorting = open;
        cx.notify();
    }

    fn put(&mut self, from: usize, to: usize, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return session::toast(t!(unavailable), cx);
        };
        let order = moved(&self.shown(), from, to);
        let ids: Vec<_> = order.iter().map(|it| it.id.as_str()).collect();
        let request = api::set_home_order(&client, &ids);
        // What isn't on Home keeps its place among the others.
        let mut order = order.into_iter();
        for part in self.parts.iter_mut().flatten().filter(|it| it.shown) {
            if let Some(next) = order.next() {
                *part = next;
            }
        }
        self.reading_parts = None;
        self.changed(cx);
        self.saving = Some(cx.spawn(async move |state, cx| {
            let answer = request.await;
            let _ = state.update(cx, |state, cx| {
                state.saving = None;
                if let Err(error) = answer {
                    session::fail(error, cx);
                }
                state.read_parts(cx);
            });
        }));
    }
}

fn name(part: &HomePart) -> SharedString {
    match part.id.as_str() {
        YOUTUBE => "YouTube Music".into(),
        SPOTIFY => format!("Spotify: {}", t!(spotify_made_for_you)).into(),
        _ => part.name.clone().unwrap_or_default().into(),
    }
}

/// The setting for what comes first on Home, and the sheet it opens, which goes anywhere on the same page.
pub(crate) fn home_order_item(cx: &mut App) -> (SettingItem, OrderSheet) {
    let state = home_state(cx);
    let shown = state.read(cx).shown();
    if state.read(cx).scroll.rows() != shown.len() {
        state.update(cx, |state, _| state.scroll = OrderScroll::new(shown.len()));
    }
    let names: Vec<_> = shown.iter().map(name).collect();
    let (opening, closing, moving) = (state.clone(), state.clone(), state.clone());
    let item = SettingItem::new("home-order", t!(fork_home_order), names.join(", "))
        .on_click(move |_, _, cx| opening.update(cx, |state, cx| state.sort(true, cx)));
    let rows = names.into_iter().map(|title| OrderRow {
        title,
        subtitle: None,
    });
    let state = state.read(cx);
    let sheet = OrderSheet::new(
        "home-order-sheet",
        t!(fork_home_order),
        rows.collect(),
        state.scroll.clone(),
        move |from, to, _, cx| moving.update(cx, |state, cx| state.put(from, to, cx)),
        move |_, cx| closing.update(cx, |state, cx| state.sort(false, cx)),
    )
    .info(t!(fork_home_order_info))
    .open(state.sorting);
    (item, sheet)
}

/// The same as a group of its own.
pub(crate) fn home_order_group(
    rows: &Rows,
    _: &SettingsPage,
    cx: &mut Context<SettingsPage>,
) -> AnyElement {
    let (item, sheet) = home_order_item(cx);
    div()
        .w_full()
        .child(rows.group(t!(own_music)).row(item))
        .child(sheet)
        .into_any_element()
}

/// What stands above YouTube Music's shelves, or below them.
pub(crate) struct HomeParts {
    state: Entity<HomeState>,
    above: bool,
}

impl HomeParts {
    pub fn new(above: bool, cx: &mut Context<Self>) -> Self {
        let state = home_state(cx);
        cx.observe(&state, |_, _, cx| cx.notify()).detach();
        Self { state, above }
    }

    /// Whether there is nothing to show.
    pub fn is_empty(&self, cx: &App) -> bool {
        let state = self.state.read(cx);
        let parts = state.parts.as_deref().unwrap_or_default();
        side(parts, self.above).all(|part| match part.id.as_str() {
            // spotify: whether its shelf has nothing
            SPOTIFY => true,
            source => !state.shelves.iter().any(|it| it.shelf.source == source),
        })
    }
}

impl Render for HomeParts {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        Artwork::begin(&session::artwork(cx), window, cx);
        let state = self.state.read(cx);
        let parts = state.parts.as_deref().unwrap_or_default();
        let parts = side(parts, self.above).map(|part| match part.id.as_str() {
            // spotify: its shelf goes here
            SPOTIFY => div(),
            source => {
                let of_source = state.shelves.iter().filter(|it| it.shelf.source == source);
                div().w_full().children(of_source.map(|row| shelf(row, cx)))
            }
        });
        div().w_full().children(parts)
    }
}

fn shelf(row: &ShelfRow, cx: &App) -> Div {
    let shelf = &row.shelf;
    let id = SharedString::from(format!("own-shelf-{}-{:?}", shelf.source, shelf.order));
    let cards = shelf.albums.iter().map(|album| {
        MediaCard::new(
            SharedString::from(format!("own-card-{}", album.id)),
            CardKind::Collection,
            album.title.clone(),
        )
        .subtitle(album.year.clone())
        .artwork(picture(album.artwork.as_deref(), cx))
        .on_open(opens(&album.id))
    });
    let title = SectionHeader::new((ElementId::from(id.clone()), "title"), label(shelf.order))
        .subtitle(shelf.name.clone());
    let strip = Strip::new(id, div().children(cards), row.scroll.clone())
        .snap(Snap::Cards(row.card_edges.clone()))
        .scrollbar(0., 16.);
    div()
        .w_full()
        .pt(px(8.))
        .pb(px(8.))
        .child(title)
        .child(strip)
}
