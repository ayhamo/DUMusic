/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

//! The looks of the user's own music: its row in the library, a genre, and the sheet that puts a list in order.

use crate::{
    components::{
        Act, Click,
        button::{Button, ButtonKind, Clickable},
        reorder::{Reorder, ReorderList},
        scrollbar::Scrollbar,
        sheet::Sheet,
        sheet_lists::SheetTitle,
        text::Text,
    },
    icons::{Icon, icon},
    t,
    theme::{Theme, typography::Role},
};
use gpui_kit::{
    base::{LayoutDirection, TestSupportExt as _},
    prelude::*,
    *,
};
use std::rc::Rc;

/// Leads from the library to the user's own.
#[derive(IntoElement)]
pub struct LibraryEntry {
    sources: SharedString,
    open: Click,
}
impl LibraryEntry {
    pub fn new(
        sources: impl Into<SharedString>,
        open: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
    ) -> Self {
        Self {
            sources: sources.into(),
            open: Box::new(open),
        }
    }
}
impl RenderOnce for LibraryEntry {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let c = Theme::current(cx).scheme;
        let rtl = LayoutDirection::global(cx).is_rtl();
        let face = div()
            .relative()
            .w_full()
            .px(px(20.))
            .py(px(12.))
            .flex()
            .items_center()
            .when(rtl, |d| d.flex_row_reverse())
            .child(icon(Icon::LibraryMusic, 28., c.on_surface))
            .child(
                div()
                    .flex_1()
                    .min_w_0()
                    .px(px(14.))
                    .child(
                        Text::new(t!(own_music))
                            .role(Role::TitleSmall)
                            .color(c.on_surface),
                    )
                    .child(Text::new(self.sources).role(Role::BodySmall).lines(1)),
            )
            .child(icon(Icon::KeyboardArrowRight, 24., c.on_surface_variant));
        Clickable {
            id: "own-library".into(),
            label: t!(own_music).into(),
            face,
            ink: c.on_surface,
            radius: 0.,
            dense: true,
            disabled: false,
            glass: false,
            checked: None,
            click: Some(self.open),
        }
        .render(window, cx)
        .w_full()
    }
}

/// A genre has nothing to show but its name.
#[derive(IntoElement)]
pub struct GenreRow {
    id: ElementId,
    name: SharedString,
    open: Click,
}
impl GenreRow {
    pub fn new(
        id: impl Into<ElementId>,
        name: impl Into<SharedString>,
        open: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
    ) -> Self {
        Self {
            id: id.into(),
            name: name.into(),
            open: Box::new(open),
        }
    }
}
impl RenderOnce for GenreRow {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let ink = Theme::current(cx).scheme.on_surface;
        Clickable {
            id: self.id,
            label: self.name.clone(),
            face: div()
                .relative()
                .w_full()
                .px(px(23.))
                .py(px(16.))
                .child(Text::new(self.name).role(Role::TitleSmall).color(ink)),
            ink,
            radius: 0.,
            dense: true,
            disabled: false,
            glass: false,
            checked: None,
            click: Some(self.open),
        }
        .render(window, cx)
        .w_full()
    }
}

/// Over what a search found in the user's own music.
#[derive(IntoElement)]
pub struct OwnHeading(pub SharedString);
impl RenderOnce for OwnHeading {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        div().w_full().px(px(20.)).py(px(8.)).child(
            Text::new(self.0)
                .role(Role::TitleMedium)
                .color(Theme::current(cx).scheme.on_background),
        )
    }
}

/// What a list says in place of rows, and the way to try again if there is one.
#[derive(IntoElement)]
pub struct Note {
    text: SharedString,
    retry: Option<Click>,
}
impl Note {
    pub fn new(text: impl Into<SharedString>) -> Self {
        Self {
            text: text.into(),
            retry: None,
        }
    }
    pub fn on_retry(
        mut self,
        retry: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
    ) -> Self {
        self.retry = Some(Box::new(retry));
        self
    }
}
impl RenderOnce for Note {
    fn render(self, _: &mut Window, _: &mut App) -> impl IntoElement {
        div()
            .w_full()
            .p(px(24.))
            .flex()
            .flex_col()
            .items_center()
            .gap(px(8.))
            .child(
                Text::new(self.text)
                    .role(Role::BodyMedium)
                    .align(TextAlign::Center),
            )
            .children(
                self.retry
                    .map(|retry| Button::new("own-retry", t!(retry)).on_click(retry)),
            )
    }
}

/// How far the list of an order sheet is and which of its rows is in hand. Whoever shows the sheet keeps it.
#[derive(Clone)]
pub struct OrderScroll {
    list: ListState,
    reorder: Reorder,
}
impl OrderScroll {
    pub fn new(rows: usize) -> Self {
        Self {
            list: ListState::new(rows, ListAlignment::Top, px(200.))
                .with_uniform_item_height(px(ORDER_ROW)),
            reorder: Reorder::default(),
        }
    }
    pub fn rows(&self) -> usize {
        self.list.item_count()
    }
}

#[derive(Clone)]
pub struct OrderRow {
    pub title: SharedString,
    pub subtitle: Option<SharedString>,
}

const ORDER_ROW: f32 = 52.;
/// What of the window's height the sheet needs for its title and what else stands around the list.
const AROUND: f32 = 220.;

type Moved = Rc<dyn Fn(usize, usize, &mut Window, &mut App)>;

/// Rows to drag into another order.
#[derive(IntoElement)]
pub struct OrderSheet {
    id: &'static str,
    title: SharedString,
    info: Option<SharedString>,
    open: bool,
    rows: Rc<Vec<OrderRow>>,
    scroll: OrderScroll,
    moved: Moved,
    save: Option<Act>,
    dismiss: Act,
}
impl OrderSheet {
    pub fn new(
        id: &'static str,
        title: impl Into<SharedString>,
        rows: Vec<OrderRow>,
        scroll: OrderScroll,
        moved: impl Fn(usize, usize, &mut Window, &mut App) + 'static,
        dismiss: impl Fn(&mut Window, &mut App) + 'static,
    ) -> Self {
        Self {
            id,
            title: title.into(),
            info: None,
            open: false,
            rows: Rc::new(rows),
            scroll,
            moved: Rc::new(moved),
            save: None,
            dismiss: Rc::new(dismiss),
        }
    }
    pub fn open(mut self, open: bool) -> Self {
        self.open = open;
        self
    }
    pub fn info(mut self, info: impl Into<SharedString>) -> Self {
        self.info = Some(info.into());
        self
    }
    /// For an order that is only made once it is confirmed.
    pub fn on_save(mut self, save: impl Fn(&mut Window, &mut App) + 'static) -> Self {
        self.save = Some(Rc::new(save));
        self
    }
}
impl RenderOnce for OrderSheet {
    fn render(self, window: &mut Window, _: &mut App) -> impl IntoElement {
        let room = f32::from(window.viewport_size().height) - AROUND;
        let height = (self.rows.len() as f32 * ORDER_ROW).min(room.max(2. * ORDER_ROW));
        let (dismiss, title) = (self.dismiss.clone(), self.title.clone());
        Sheet::new(self.id)
            .label(self.title)
            .open(self.open)
            .on_dismiss(move |window, cx| dismiss(window, cx))
            .child(move || {
                let close = self.dismiss.clone();
                let (rows, moved) = (self.rows.clone(), self.moved.clone());
                let list = ReorderList::new(
                    "order-list",
                    self.scroll.list.clone(),
                    self.scroll.reorder.clone(),
                    rows.len(),
                    move |index, _, cx| {
                        let row = rows.get(index).cloned();
                        row.map_or_else(
                            || div().into_any_element(),
                            |row| order_row(row, cx).into_any_element(),
                        )
                    },
                )
                .after_header(0)
                .on_move(move |from, to, window, cx| moved(from, to, window, cx));
                div()
                    .w_full()
                    .pb(px(16.))
                    .child(SheetTitle::new(title.clone(), move |window, cx| {
                        close(window, cx)
                    }))
                    .children(self.info.clone().map(|info| {
                        div()
                            .px(px(20.))
                            .pb(px(8.))
                            .child(Text::new(info).role(Role::BodySmall))
                    }))
                    .children(self.save.clone().map(|save| {
                        div().w_full().px(px(12.)).flex().justify_end().child(
                            Button::new("order-save", t!(save))
                                .kind(ButtonKind::Text)
                                .on_click(move |_, window, cx| save(window, cx)),
                        )
                    }))
                    .child(
                        div()
                            .id("order-rows")
                            .test_support()
                            .relative()
                            .w_full()
                            .h(px(height))
                            // The sheet would follow the same drag.
                            .on_mouse_down(MouseButton::Left, |_, _, cx| cx.stop_propagation())
                            .child(list)
                            .child(
                                div()
                                    .absolute()
                                    .top_0()
                                    .bottom_0()
                                    .right_0()
                                    .w(px(4.))
                                    .child(Scrollbar::vertical(
                                        "order-scrollbar",
                                        self.scroll.list.clone(),
                                    )),
                            ),
                    )
            })
    }
}

fn order_row(row: OrderRow, cx: &App) -> Div {
    let colors = Theme::current(cx).sheet_colors();
    div()
        .w_full()
        .h(px(ORDER_ROW))
        .px(px(12.))
        .flex()
        .items_center()
        .gap(px(6.))
        .cursor_grab()
        .when(LayoutDirection::global(cx).is_rtl(), |d| {
            d.flex_row_reverse()
        })
        .child(
            div()
                .p(px(8.))
                .flex_shrink_0()
                .child(icon(Icon::DragHandle, 24., colors.subtitle)),
        )
        .child(
            div()
                .flex_1()
                .min_w_0()
                .child(
                    Text::new(row.title)
                        .role(Role::TitleSmall)
                        .color(colors.content)
                        .lines(1),
                )
                .children(row.subtitle.map(|text| {
                    Text::new(text)
                        .role(Role::BodySmall)
                        .color(colors.subtitle)
                        .lines(1)
                })),
        )
}
