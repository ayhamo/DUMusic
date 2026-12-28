/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The best part on a player, and what the sheets about it and about the canvas are drawn with.

use crate::{
    artwork::Picture,
    components::{
        Act,
        button::{Button, ButtonKind, Clickable},
        icon_button::IconButton,
        progress::Progress,
        slider::Slider,
        take_click,
        text::Text,
    },
    icons::{Icon, icon},
    models::player::format_duration,
    t,
    theme::{Theme, typography::Role},
};
use gpui_kit::{base::LayoutDirection, prelude::*, *};
use std::rc::Rc;

const DOT: f32 = 6.;

/// The best part of the song playing: where it is marked, and the way to it while that is ahead.
#[derive(Clone, Default)]
pub struct BestPart {
    /// Along the seek bar, 0 to 1.
    pub mark: Option<f32>,
    pub skip: Option<Act>,
}

impl BestPart {
    /// The dot over a seek bar this wide, whose ends keep `inset` clear.
    pub(in crate::components) fn dot(&self, width: f32, inset: f32, ink: Hsla) -> Option<Div> {
        let at = inset + (width - 2. * inset).max(0.) * self.mark? - DOT / 2.;
        Some(
            div()
                .absolute()
                .top_0()
                .bottom_0()
                .left(px(at))
                .flex()
                .items_center()
                .child(div().size(px(DOT)).rounded_full().bg(ink)),
        )
    }

    /// It stands between the two times. Without an `ink` it has theirs.
    pub(in crate::components) fn button(
        &self,
        role: Role,
        ink: Option<Hsla>,
    ) -> Option<SkipButton> {
        self.skip.clone().map(|skip| SkipButton { skip, role, ink })
    }
}

#[derive(IntoElement)]
pub(in crate::components) struct SkipButton {
    skip: Act,
    role: Role,
    ink: Option<Hsla>,
}

impl RenderOnce for SkipButton {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let ink = self.role.resolve(&Theme::current(cx), None, self.ink).color;
        let skip = self.skip;
        let face = div()
            .relative()
            .flex()
            .flex_shrink_0()
            .items_center()
            .gap(px(4.))
            .px(px(8.))
            .rounded_full()
            .child(icon(Icon::FastForward, 14., ink))
            .child(Text::new(t!(best_part)).role(self.role).color(ink).lines(1));
        Clickable {
            id: "best-part".into(),
            label: t!(best_part).into(),
            face,
            ink,
            radius: 12.,
            dense: true,
            disabled: false,
            glass: false,
            checked: None,
            click: Some(Box::new(move |_, window, cx| {
                take_click(cx);
                skip(window, cx);
            })),
        }
        .render(window, cx)
    }
}

/// Small words in a sheet, this far from its sides.
#[derive(IntoElement)]
pub struct Note {
    pub text: SharedString,
    pub side: f32,
}

impl RenderOnce for Note {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let color = Theme::current(cx).sheet_colors().subtitle;
        div()
            .w_full()
            .px(px(self.side))
            .pb(px(8.))
            .child(Text::new(self.text).role(Role::BodySmall).color(color))
    }
}

/// Chips under a title, that take as many lines as they need.
#[derive(IntoElement)]
pub struct Choices {
    pub title: SharedString,
    pub chips: Vec<AnyElement>,
}

impl RenderOnce for Choices {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let color = Theme::current(cx).sheet_colors().content;
        div()
            .w_full()
            .px(px(20.))
            .py(px(8.))
            .child(Text::new(self.title).role(Role::TitleSmall).color(color))
            .child(
                div()
                    .flex()
                    .flex_wrap()
                    .gap_x(px(8.))
                    .when(LayoutDirection::global(cx).is_rtl(), |row| {
                        row.flex_row_reverse()
                    })
                    .children(self.chips),
            )
    }
}

/// The list of videos is on its way.
#[derive(IntoElement)]
pub struct VideosLoading;

impl RenderOnce for VideosLoading {
    fn render(self, _: &mut Window, _: &mut App) -> impl IntoElement {
        div().px(px(32.)).py(px(8.)).child(
            Progress::circular("canvas-videos-loading", t!(loading))
                .extent(24.)
                .stroke(2.),
        )
    }
}

/// A video a canvas can be made from.
#[derive(IntoElement)]
pub struct VideoRow {
    pub id: SharedString,
    pub picture: Picture,
    pub title: SharedString,
    pub note: SharedString,
    /// Its loop is being made.
    pub trying: bool,
    pub disabled: bool,
    pub pick: Act,
}

impl RenderOnce for VideoRow {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let colors = Theme::current(cx).sheet_colors();
        let id = ElementId::from(self.id);
        let pick = self.pick;
        let face = div()
            .relative()
            .w_full()
            .flex()
            .items_center()
            .when(LayoutDirection::global(cx).is_rtl(), |row| {
                row.flex_row_reverse()
            })
            .gap(px(12.))
            .px(px(20.))
            .py(px(6.))
            .child(
                div()
                    .w(px(80.))
                    .h(px(45.))
                    .flex_shrink_0()
                    .child(self.picture.paint((id.clone(), "picture"), 4.)),
            )
            .child(
                div()
                    .flex_1()
                    .min_w_0()
                    .child(
                        Text::new(self.title.clone())
                            .role(Role::TitleSmall)
                            .color(colors.content)
                            .lines(1),
                    )
                    .child(
                        Text::new(self.note)
                            .role(Role::BodySmall)
                            .color(colors.subtitle)
                            .lines(1),
                    ),
            )
            .children(self.trying.then(|| {
                Progress::circular((id.clone(), "trying"), t!(loading))
                    .extent(20.)
                    .stroke(2.)
            }));
        Clickable {
            id,
            label: self.title,
            face,
            ink: colors.content,
            radius: 0.,
            dense: true,
            disabled: self.disabled,
            glass: false,
            checked: None,
            click: Some(Box::new(move |_, window, cx| pick(window, cx))),
        }
        .render(window, cx)
        .w_full()
    }
}

/// Where the best part starts, moved five seconds at a time or to where the song is now.
#[derive(IntoElement)]
pub struct StartRow {
    pub start_ms: i64,
    pub back: Act,
    pub forward: Act,
    pub now: Act,
}

impl RenderOnce for StartRow {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let color = Theme::current(cx).sheet_colors().content;
        let step = |id: &'static str, symbol, label: &'static str, act: Act| {
            IconButton::new(id, symbol, label)
                .color(color)
                .on_click(move |_, window, cx| act(window, cx))
        };
        let now = self.now;
        div()
            .w_full()
            .py(px(8.))
            .flex()
            .items_center()
            .justify_center()
            .gap(px(16.))
            .child(step("best-part-back", Icon::Replay5, "-5 s", self.back))
            .child(
                Text::new(format_duration(self.start_ms))
                    .role(Role::TitleLarge)
                    .color(color)
                    .lines(1),
            )
            .child(step(
                "best-part-forward",
                Icon::Forward5,
                "+5 s",
                self.forward,
            ))
            .child(
                Button::new("best-part-now", t!(best_part_now))
                    .kind(ButtonKind::Text)
                    .on_click(move |_, window, cx| now(window, cx)),
            )
    }
}

/// A bar over the whole song to pick where the best part starts.
#[derive(IntoElement)]
pub struct StartBar {
    pub start_ms: i64,
    pub length_ms: i64,
    pub width: f32,
    pub pick: Rc<dyn Fn(i64, &mut Window, &mut App)>,
}

impl RenderOnce for StartBar {
    fn render(self, _: &mut Window, _: &mut App) -> impl IntoElement {
        let (length, pick) = (self.length_ms, self.pick);
        let at = if length > 0 {
            self.start_ms as f32 / length as f32
        } else {
            0.
        };
        div().w_full().px(px(20.)).pb(px(8.)).child(
            Slider::new("best-part-bar", t!(your_best_part), at)
                .length(self.width - 40.)
                .disabled(length <= 0)
                .on_change(move |part, window, cx| {
                    pick((f64::from(part) * length as f64) as i64, window, cx)
                }),
        )
    }
}

/// The button a sheet ends with, at its far side.
#[derive(IntoElement)]
pub struct SaveButton(pub Act);

impl RenderOnce for SaveButton {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let save = self.0;
        div()
            .w_full()
            .px(px(12.))
            .flex()
            .when(!LayoutDirection::global(cx).is_rtl(), |row| {
                row.justify_end()
            })
            .child(
                Button::new("best-part-save", t!(save))
                    .kind(ButtonKind::Text)
                    .on_click(move |_, window, cx| save(window, cx)),
            )
    }
}

/// The clip of a song over its still cover, cut to the same corners.
#[derive(IntoElement)]
pub struct MovingCover {
    /// The clip's own first picture, so that the cover does not show through while it loads.
    pub still: Picture,
    pub clip: AnyElement,
    pub radius: f32,
}

impl RenderOnce for MovingCover {
    fn render(self, _: &mut Window, _: &mut App) -> impl IntoElement {
        div()
            .absolute()
            .inset_0()
            .child(
                div()
                    .absolute()
                    .inset_0()
                    .child(self.still.paint("moving-cover-still", self.radius).bare()),
            )
            .child(div().absolute().inset_0().child(self.clip))
    }
}

#[cfg(test)]
mod tests {
    use super::BestPart;
    use gpui_kit::white;

    #[::core::prelude::v1::test]
    fn there_is_a_dot_only_for_a_marked_part() {
        assert!(BestPart::default().dot(300., 4., white()).is_none());
        let marked = BestPart {
            mark: Some(0.5),
            skip: None,
        };
        assert!(marked.dot(300., 4., white()).is_some());
    }
}
