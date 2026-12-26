/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

//! The tools above the queue, the saved queues and the order of a page's songs.

use crate::{
    components::{
        Anchor,
        button::{Button, ButtonKind, Clickable},
        icon_button::IconButton,
        menu::{Menu, MenuItem},
        pad_inline,
        text::Text,
    },
    icons::{Icon, icon},
    models::{
        fork::queue::{PageSort, SavedQueue},
        player::format_duration,
    },
    t,
    theme::{Theme, typography::Role},
};
use gpui_kit::{base::LayoutDirection, prelude::*, *};
use std::rc::Rc;

type Click = Box<dyn Fn(&ClickEvent, &mut Window, &mut App)>;

/// Undo, while there is something to take back, and the way to the saved queues (QueueTools.kt).
#[derive(IntoElement)]
pub struct QueueToolsRow {
    pub can_undo: bool,
    pub undo: Click,
    pub saved: Click,
}
impl RenderOnce for QueueToolsRow {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        let (undo, saved) = (self.undo, self.saved);
        div()
            .w_full()
            .px(px(10.))
            .flex()
            .items_center()
            .when(LayoutDirection::global(cx).is_rtl(), |d| {
                d.flex_row_reverse()
            })
            .children(self.can_undo.then(|| {
                Button::new("queue-undo", t!(fork_undo))
                    .kind(ButtonKind::Text)
                    .on_click(undo)
            }))
            .child(
                Button::new("queue-saved", t!(fork_saved_queues))
                    .kind(ButtonKind::Text)
                    .on_click(saved),
            )
    }
}

/// The title of the saved queues, and the button that puts one more aside.
#[derive(IntoElement)]
pub struct SavedQueuesHeader {
    pub can_save: bool,
    pub save: Click,
}
impl RenderOnce for SavedQueuesHeader {
    fn render(self, _: &mut Window, cx: &mut App) -> impl IntoElement {
        div()
            .px(px(16.))
            .py(px(8.))
            .flex()
            .items_center()
            .when(LayoutDirection::global(cx).is_rtl(), |d| {
                d.flex_row_reverse()
            })
            .child(
                div()
                    .flex_1()
                    .min_w_0()
                    .child(Text::new(t!(fork_saved_queues)).role(Role::TitleMedium))
                    .child(Text::new(t!(fork_saved_queues_description)).role(Role::BodySmall)),
            )
            .child(
                Button::new("queue-save", t!(fork_save_queue))
                    .kind(ButtonKind::Text)
                    .disabled(!self.can_save)
                    .on_click(self.save),
            )
    }
}

#[derive(IntoElement)]
pub struct SavedQueueRow {
    pub queue: SavedQueue,
    pub play: Click,
    pub delete: Click,
}
impl RenderOnce for SavedQueueRow {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let (queue, scheme) = (self.queue, Theme::current(cx).scheme);
        let rtl = LayoutDirection::global(cx).is_rtl();
        let place = t!(
            fork_saved_queue_place,
            queue.index + 1,
            queue.size,
            format_duration(queue.position_ms)
        );
        let id = |part: &str| SharedString::from(format!("saved-queue-{part}-{}", queue.id));
        let face = pad_inline(div(), 16., 4., rtl)
            .relative()
            .w_full()
            .py(px(6.))
            .flex()
            .items_center()
            .when(rtl, |d| d.flex_row_reverse())
            .child(
                div()
                    .flex_1()
                    .min_w_0()
                    .child(
                        Text::new(queue.name.clone())
                            .role(Role::TitleSmall)
                            .lines(1),
                    )
                    .child(Text::new(place).role(Role::BodySmall)),
            )
            .child(
                IconButton::new(id("delete"), Icon::Delete, t!(delete))
                    .color(scheme.on_surface_variant)
                    .on_click(self.delete),
            );
        Clickable {
            id: id("play").into(),
            label: queue.name.into(),
            face,
            ink: scheme.on_surface,
            radius: 0.,
            dense: true,
            disabled: false,
            glass: false,
            checked: None,
            click: Some(self.play),
        }
        .render(window, cx)
        .w_full()
    }
}

fn sort_name(sort: PageSort) -> &'static str {
    match sort {
        PageSort::Original => t!(fork_sort_original),
        PageSort::Reversed => t!(fork_sort_reversed),
        PageSort::Title => t!(fork_sort_title),
        PageSort::TitleReversed => t!(fork_sort_title_reversed),
    }
}

/// The order of a page's songs, and the menu to choose it from (PageSortButton.kt).
#[derive(IntoElement)]
pub struct PageSortButton {
    pub sort: PageSort,
    pub pick: Rc<dyn Fn(PageSort, &mut Window, &mut App)>,
}
impl RenderOnce for PageSortButton {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let rtl = LayoutDirection::global(cx).is_rtl();
        let open = window.use_keyed_state("page-order-open", cx, |_, _| false);
        let anchor = window
            .use_keyed_state("page-order-anchor", cx, |_, _| Anchor::default())
            .read(cx)
            .clone();
        let show = |shown: bool| {
            let open = open.clone();
            move |cx: &mut App| {
                open.update(cx, |open, cx| {
                    *open = shown;
                    cx.notify();
                });
            }
        };
        let (opened, dismissed) = (show(true), show(false));
        let label = format!("{}: {}", t!(sort_by), sort_name(self.sort));
        let pill = Clickable {
            id: "page-order".into(),
            label: label.clone().into(),
            face: div()
                .relative()
                .px(px(14.))
                .py(px(8.))
                .flex()
                .items_center()
                .gap(px(6.))
                .rounded_full()
                .bg(white().opacity(0.12))
                .when(rtl, |d| d.flex_row_reverse())
                .child(icon(Icon::Sort, 20., white()))
                .child(Text::new(label).role(Role::BodySmall).color(white())),
            ink: white(),
            radius: 18.,
            dense: true,
            disabled: false,
            glass: false,
            checked: None,
            click: Some(Box::new(move |_, _, cx| opened(cx))),
        }
        .render(window, cx);
        let mut menu = Menu::new("page-order-menu", anchor.clone())
            .text(Role::BodyMedium)
            .width(280.) // by itself it leaves no room for the tick
            .open(*open.read(cx))
            .on_dismiss(move |_, cx| dismissed(cx));
        for sort in PageSort::ALL {
            let pick = self.pick.clone();
            menu = menu.item(
                MenuItem::new(sort_name(sort), move |window, cx| pick(sort, window, cx))
                    .picked(sort == self.sort),
            );
        }
        div().flex().when(rtl, |d| d.flex_row_reverse()).child(
            div()
                .relative()
                .child(anchor.measure())
                .child(pill)
                .child(menu),
        )
    }
}
