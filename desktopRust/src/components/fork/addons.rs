/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What the sheets of the add-ons and the players' badge are drawn with.

use crate::{
    components::{
        Act,
        button::{Button, ButtonKind},
        chip::Chip,
        pad_inline,
        progress::Progress,
        text::Text,
        text_field::OutlinedTextField,
    },
    t,
    theme::{Theme, typography::Role},
};
use gpui_kit::{base::LayoutDirection, prelude::*, *};
use std::rc::Rc;

/// The badge under the times, for the players without a line of figures.
#[derive(IntoElement)]
pub struct BadgeLine(pub &'static str);
impl RenderOnce for BadgeLine {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let ink = Theme::current(cx).scheme.on_surface_variant;
        div().w_full().child(
            Text::new(self.0)
                .role(Role::BodySmall)
                .color(ink)
                .align(TextAlign::Center)
                .lines(1),
        )
    }
}

/// Small words in a sheet.
pub fn note(text: impl Into<SharedString>, cx: &App) -> Div {
    let ink = Theme::current(cx).sheet_colors().subtitle;
    div()
        .w_full()
        .px(px(20.))
        .child(Text::new(text).role(Role::BodySmall).color(ink))
}

/// What a sheet has to say first.
pub fn notice(text: impl Into<SharedString>, cx: &App) -> Div {
    let ink = Theme::current(cx).sheet_colors().content;
    div()
        .w_full()
        .px(px(20.))
        .py(px(8.))
        .child(Text::new(text).role(Role::BodyMedium).color(ink))
}

type Pick = Rc<dyn Fn(usize, &mut Window, &mut App)>;

/// A few things to choose one of, under what they are about.
#[derive(IntoElement)]
pub struct Choice {
    id: &'static str,
    title: SharedString,
    info: Option<SharedString>,
    options: Vec<SharedString>,
    picked: Option<usize>,
    pick: Pick,
}
impl Choice {
    pub fn new(
        id: &'static str,
        title: impl Into<SharedString>,
        options: Vec<SharedString>,
        picked: Option<usize>,
        pick: impl Fn(usize, &mut Window, &mut App) + 'static,
    ) -> Self {
        Self {
            id,
            title: title.into(),
            info: None,
            options,
            picked,
            pick: Rc::new(pick),
        }
    }
    pub fn info(mut self, info: impl Into<SharedString>) -> Self {
        self.info = Some(info.into());
        self
    }
}
impl RenderOnce for Choice {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let colors = Theme::current(cx).sheet_colors();
        let rtl = LayoutDirection::global(cx).is_rtl();
        let (id, picked, pick) = (self.id, self.picked, self.pick);
        div()
            .w_full()
            .px(px(20.))
            .py(px(8.))
            .child(
                Text::new(self.title)
                    .role(Role::TitleSmall)
                    .color(colors.content),
            )
            .children(
                self.info
                    .map(|info| Text::new(info).role(Role::BodySmall).color(colors.subtitle)),
            )
            .child(
                div()
                    .mt(px(8.))
                    .w_full()
                    .flex()
                    .flex_wrap()
                    .gap(px(8.))
                    .when(rtl, |el| el.flex_row_reverse())
                    .children(self.options.into_iter().enumerate().map(|(at, label)| {
                        let (pick, chosen) = (pick.clone(), picked == Some(at));
                        Chip::new((id, at), label).selected(chosen).on_click(
                            move |_, window, cx| {
                                if !chosen {
                                    pick(at, window, cx);
                                }
                            },
                        )
                    })),
            )
    }
}

type Typed = Rc<dyn Fn(SharedString, &mut Window, &mut App)>;

/// Where an add-on's address goes in, and what became of the last one.
#[derive(IntoElement)]
pub struct AddressForm {
    pub address: SharedString,
    pub working: bool,
    pub said: Option<SharedString>,
    pub typed: Typed,
    pub add: Act,
}
impl RenderOnce for AddressForm {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let rtl = LayoutDirection::global(cx).is_rtl();
        let empty = self.address.trim().is_empty();
        let (typed, add, submit) = (self.typed, self.add.clone(), self.add);
        div()
            .w_full()
            .child(
                div().w_full().px(px(20.)).py(px(8.)).child(
                    OutlinedTextField::new("addon-address", self.address, t!(addons_address))
                        .role(Role::BodyMedium)
                        .fill_width()
                        .disabled(self.working)
                        .on_change(move |text, window, cx| typed(text, window, cx))
                        .on_submit(move |window, cx| submit(window, cx)),
                ),
            )
            .children(self.said.map(|said| note(said, cx)))
            .child(
                pad_inline(div(), 20., 12., rtl)
                    .w_full()
                    .flex()
                    .items_center()
                    .justify_end()
                    .when(rtl, |el| el.flex_row_reverse())
                    .gap(px(8.))
                    .children(self.working.then(|| {
                        Progress::circular("addon-adding", t!(addons_add))
                            .extent(20.)
                            .stroke(2.)
                    }))
                    .child(
                        Button::new("addon-add", t!(addons_add))
                            .kind(ButtonKind::Text)
                            .disabled(empty || self.working)
                            .on_click(move |_, window, cx| add(window, cx)),
                    ),
            )
    }
}
