/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What the sheets of the user's own music are made of.

use crate::{
    components::{
        Click, button::Clickable, icon_button::IconButton, pad_inline, progress::Progress,
        text::Text,
    },
    icons::Icon,
    t,
    theme::{Theme, typography::Role},
};
use gpui_kit::{base::LayoutDirection, prelude::FluentBuilder as _, *};

const SIDE: f32 = 20.;

/// A few words in a sheet: how something is, or what went wrong.
#[derive(IntoElement)]
pub struct SheetNote {
    text: SharedString,
    problem: bool,
}
impl SheetNote {
    pub fn new(text: impl Into<SharedString>) -> Self {
        Self {
            text: text.into(),
            problem: false,
        }
    }
    pub fn problem(text: impl Into<SharedString>) -> Self {
        Self {
            text: text.into(),
            problem: true,
        }
    }
}
impl RenderOnce for SheetNote {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let theme = Theme::current(cx);
        let ink = if self.problem {
            theme.scheme.error
        } else {
            theme.sheet_colors().subtitle
        };
        div()
            .w_full()
            .px(px(SIDE))
            .py(px(8.))
            .child(Text::new(self.text).role(Role::BodyMedium).color(ink))
    }
}

/// What stands over a few rows.
#[derive(IntoElement)]
pub struct SheetHeading(pub SharedString);
impl RenderOnce for SheetHeading {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let ink = Theme::current(cx).sheet_colors().content;
        div()
            .w_full()
            .px(px(SIDE))
            .pt(px(8.))
            .child(Text::new(self.0).role(Role::TitleSmall).color(ink))
    }
}

/// A row that is only words, to choose or to do something.
#[derive(IntoElement)]
pub struct TextRow {
    id: ElementId,
    label: SharedString,
    click: Click,
}
impl TextRow {
    pub fn new(
        id: impl Into<ElementId>,
        label: impl Into<SharedString>,
        click: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
    ) -> Self {
        Self {
            id: id.into(),
            label: label.into(),
            click: Box::new(click),
        }
    }
}
impl RenderOnce for TextRow {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let ink = Theme::current(cx).sheet_colors().content;
        let face = div().w_full().px(px(SIDE)).py(px(14.)).child(
            Text::new(self.label.clone())
                .role(Role::TitleSmall)
                .color(ink),
        );
        Clickable {
            id: self.id,
            label: self.label,
            face,
            ink,
            radius: 0.,
            dense: true,
            disabled: false,
            glass: false,
            checked: None,
            click: Some(self.click),
        }
        .render(window, cx)
        .w_full()
    }
}

/// Something of the user's that a press on the end of the row takes away.
#[derive(IntoElement)]
pub struct TakenRow {
    id: SharedString,
    title: Option<SharedString>,
    text: SharedString,
    symbol: Icon,
    label: SharedString,
    click: Click,
}
impl TakenRow {
    pub fn new(
        id: impl Into<SharedString>,
        text: impl Into<SharedString>,
        symbol: Icon,
        label: impl Into<SharedString>,
        click: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
    ) -> Self {
        Self {
            id: id.into(),
            title: None,
            text: text.into(),
            symbol,
            label: label.into(),
            click: Box::new(click),
        }
    }
    /// Stands over the text, which is smaller then.
    pub fn title(mut self, title: impl Into<SharedString>) -> Self {
        self.title = Some(title.into());
        self
    }
}
impl RenderOnce for TakenRow {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let colors = Theme::current(cx).sheet_colors();
        let rtl = LayoutDirection::global(cx).is_rtl();
        let role = if self.title.is_some() {
            Role::BodySmall
        } else {
            Role::BodyMedium
        };
        pad_inline(div().w_full(), SIDE, 8., rtl)
            .flex()
            .items_center()
            .when(rtl, |el| el.flex_row_reverse())
            .child(
                div()
                    .flex_1()
                    .min_w_0()
                    .py(px(6.))
                    .children(self.title.map(|title| {
                        Text::new(title)
                            .role(Role::TitleSmall)
                            .color(colors.content)
                            .lines(1)
                    }))
                    .child(Text::new(self.text).role(role).color(colors.subtitle)),
            )
            .child(
                IconButton::new(self.id, self.symbol, self.label)
                    .color(colors.subtitle)
                    .on_click(self.click),
            )
    }
}

/// One thing known of a song, with its name beside it.
#[derive(IntoElement)]
pub struct FactRow {
    label: SharedString,
    value: AnyElement,
    text: bool,
}
impl FactRow {
    const LABEL: f32 = 110.;

    pub fn text(label: impl Into<SharedString>, value: impl Into<SharedString>) -> Self {
        Self {
            label: label.into(),
            value: Text::new(value).role(Role::BodyMedium).into_any_element(),
            text: true,
        }
    }
    pub fn stars(label: impl Into<SharedString>, stars: Stars) -> Self {
        Self {
            label: label.into(),
            value: stars.into_any_element(),
            text: false,
        }
    }
}
impl RenderOnce for FactRow {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let colors = Theme::current(cx).sheet_colors();
        div()
            .w_full()
            .px(px(SIDE))
            .when(self.text, |el| el.py(px(6.)))
            .flex()
            .when(!self.text, |el| el.items_center())
            .when(LayoutDirection::global(cx).is_rtl(), |el| {
                el.flex_row_reverse()
            })
            .child(
                // The first star's button has room around it, so its label ends sooner.
                div()
                    .w(px(if self.text { Self::LABEL } else { 98. }))
                    .flex_shrink_0()
                    .child(
                        Text::new(self.label)
                            .role(Role::BodyMedium)
                            .color(colors.subtitle),
                    ),
            )
            .child(
                div()
                    .flex_1()
                    .min_w_0()
                    .text_color(colors.content)
                    .child(self.value),
            )
    }
}

type Rate = std::rc::Rc<dyn Fn(u32, &mut Window, &mut App)>;

/// Five stars to press.
#[derive(IntoElement)]
pub struct Stars {
    rating: u32,
    enabled: bool,
    rate: Rate,
}
impl Stars {
    pub fn new(
        rating: u32,
        enabled: bool,
        rate: impl Fn(u32, &mut Window, &mut App) + 'static,
    ) -> Self {
        Self {
            rating,
            enabled,
            rate: std::rc::Rc::new(rate),
        }
    }
}
impl RenderOnce for Stars {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let ink = Theme::current(cx).sheet_colors().content;
        div().flex().children((1..=5).map(|star| {
            let rate = self.rate.clone();
            let symbol = if star <= self.rating {
                Icon::Star
            } else {
                Icon::StarBorder
            };
            IconButton::new(("own-star", star as usize), symbol, t!(own_rate, star))
                .color(ink)
                .disabled(!self.enabled)
                .on_click(move |_, window, cx| rate(star, window, cx))
        }))
    }
}

/// Turns where the button stood, until what it asked for is done.
#[derive(IntoElement)]
pub struct SheetBusy;
impl RenderOnce for SheetBusy {
    fn render(self, _: &mut Window, _: &mut App) -> impl IntoElement {
        div().px(px(SIDE)).py(px(12.)).child(
            Progress::circular("own-busy", t!(loading))
                .extent(24.)
                .stroke(2.),
        )
    }
}

/// Fields and buttons that stand by themselves, in line with the rows.
pub fn field_room() -> Div {
    div().w_full().px(px(SIDE)).py(px(4.))
}

/// A button's own padding is part of the way to its words.
pub fn button_room() -> Div {
    div().w_full().px(px(12.)).flex()
}

/// A field with its button at the end of the same line.
pub fn field_with(field: impl IntoElement, button: impl IntoElement, cx: &App) -> Div {
    field_room()
        .flex()
        .items_center()
        .when(LayoutDirection::global(cx).is_rtl(), |el| {
            el.flex_row_reverse()
        })
        .child(div().flex_1().min_w_0().child(field))
        .child(button)
}
