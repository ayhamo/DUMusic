/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

//! Undo and the saved queues (QueueTools.kt, SavedQueuesSheet.kt), and the order of a page's songs.

use super::on_change;
use crate::{
    api::{self, Client, Request},
    components::{
        fork::queue::{PageSortButton, QueueToolsRow, SavedQueueRow, SavedQueuesHeader},
        sheet::{Sheet, SheetHandle},
    },
    models::fork::queue::{PageSort, QueueTools},
    theme::Theme,
    ui::{
        menus::{Me, Menu, end, show},
        session,
    },
};
use gpui_kit::*;
use std::rc::Rc;

/// Undo and the saved queues as the server has them.
struct Tools {
    now: QueueTools,
    reading: Task<()>,
    /// Holds the keyboard once a pressed Undo is gone, or Escape would no longer reach the sheet.
    focus: FocusHandle,
    undone: bool,
}
impl Tools {
    fn new(cx: &mut Context<Self>) -> Self {
        on_change("queue", cx, Self::read);
        let mut tools = Self {
            now: QueueTools::default(),
            reading: Task::ready(()),
            focus: cx.focus_handle(),
            undone: false,
        };
        tools.read(cx);
        tools
    }

    fn read(&mut self, cx: &mut Context<Self>) {
        if let Some(client) = session::client(cx) {
            let request = api::fork::queue::tools(&client);
            self.reading = cx.spawn(async move |tools, cx| {
                if let Ok(now) = request.await {
                    let _ = tools.update(cx, |tools, cx| {
                        tools.now = now;
                        cx.notify();
                    });
                }
            });
        }
    }
}

fn post(request: impl FnOnce(&Client) -> Request<()>, cx: &mut App) {
    if let Some(client) = session::client(cx) {
        let request = request(&client);
        cx.spawn(async move |cx| {
            if let Err(error) = request.await {
                cx.update(|cx| session::fail(error, cx));
            }
        })
        .detach();
    }
}

/// The row above the songs of the queue, wherever they are shown.
#[derive(IntoElement)]
pub(crate) struct AboveQueue;
impl RenderOnce for AboveQueue {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let tools = window.use_keyed_state("queue-tools", cx, |_, cx| Tools::new(cx));
        let can_undo = tools.read(cx).now.can_undo;
        let focus = tools.read(cx).focus.clone();
        if !can_undo && tools.read(cx).undone {
            tools.update(cx, |tools, _| tools.undone = false);
            window.focus(&focus, cx);
        }
        div().w_full().track_focus(&focus).child(QueueToolsRow {
            can_undo,
            undo: Box::new(move |_, _, cx| {
                tools.update(cx, |tools, _| tools.undone = true);
                post(api::fork::queue::undo, cx)
            }),
            saved: Box::new(|_, _, cx| saved_queues(cx)),
        })
    }
}

struct SavedQueues {
    me: Me,
    tools: Entity<Tools>,
}

pub(crate) fn saved_queues(cx: &mut App) {
    show(cx, |me, cx| {
        let tools = cx.new(Tools::new);
        cx.observe(&tools, |_, _, cx| cx.notify()).detach();
        cx.observe(&session::playing(cx), |_, _, cx| cx.notify())
            .detach();
        SavedQueues { me, tools }
    });
}

impl Menu for SavedQueues {
    fn dress(&self, sheet: Sheet, cx: &App) -> Sheet {
        sheet.color(Theme::current(cx).scheme.surface_container_high)
    }
}

impl Render for SavedQueues {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let me = self.me;
        let player = session::playing(cx).read(cx).player.as_ref();
        let can_save = player.is_some_and(|player| player.video_id.is_some());
        let saved = self.tools.read(cx).now.saved.clone();
        div()
            .id("saved-queues")
            .child(SheetHandle)
            .child(SavedQueuesHeader {
                can_save,
                save: Box::new(|_, _, cx| post(api::fork::queue::save, cx)),
            })
            .children(saved.into_iter().map(|queue| {
                let id = queue.id;
                SavedQueueRow {
                    queue,
                    play: Box::new(move |_, _, cx| {
                        post(|client| api::fork::queue::play(client, id), cx);
                        me.close(cx);
                    }),
                    delete: Box::new(move |_, _, cx| {
                        post(|client| api::fork::queue::delete(client, id), cx);
                    }),
                }
            }))
            .child(end())
    }
}

/// The button for a page's order, under what its header says.
pub(crate) fn sort_button<T: 'static>(
    sort: PageSort,
    cx: &Context<T>,
    pick: fn(&mut T, PageSort, &mut Context<T>),
) -> Div {
    let page = cx.weak_entity();
    div().px(px(32.)).pb(px(8.)).child(PageSortButton {
        sort,
        pick: Rc::new(move |sort, _, cx| {
            let _ = page.update(cx, |page, cx| pick(page, sort, cx));
        }),
    })
}
