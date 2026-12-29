/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use super::{answered, show_transitions};
use crate::{
    api::fork::mix as api,
    components::button::{Button, ButtonKind},
    models::fork::mix::Queue,
    t,
    theme::typography::Role,
    ui::{fork::on_change, session},
};
use gpui_kit::{base::LayoutDirection, prelude::*, *};

/// Over the queue: the way to its transitions, and its songs in the order that mixes best.
#[derive(IntoElement)]
pub(crate) struct QueueButtons;

impl RenderOnce for QueueButtons {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        window.use_keyed_state("mix-buttons", cx, |_, cx| {
            on_change("mix", cx, Buttons::read);
            let mut buttons = Buttons {
                queue: super::pill::now(cx), // known before the answer, so the list does not move down
                sorting: false,
                reading: Task::ready(()),
            };
            buttons.read(cx);
            buttons
        })
    }
}

struct Buttons {
    queue: Queue,
    sorting: bool,
    reading: Task<()>,
}

impl Buttons {
    fn read(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let request = api::queue(&client);
        self.reading = cx.spawn(async move |this, cx| {
            let Ok(queue) = request.await else { return };
            let _ = this.update(cx, |this, cx| {
                if this.queue != queue {
                    this.queue = queue;
                    cx.notify();
                }
            });
        });
    }

    fn sort(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        self.sorting = true;
        cx.notify();
        let request = api::best(&client);
        // The queue may be closed before the answer is there.
        cx.spawn(async move |this, cx| {
            let answer = request.await;
            let _ = this.update(cx, |this, cx| {
                this.sorting = false;
                cx.notify();
            });
            cx.update(|cx| match answer {
                Ok(answer) => session::toast(super::words::sorted(&answer), cx),
                Err(error) => session::fail(error, cx),
            });
        })
        .detach();
    }
}

fn button(id: &'static str, label: &'static str) -> Button {
    Button::new(id, label)
        .kind(ButtonKind::Text)
        .role(Role::BodySmall)
}

impl Render for Buttons {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let rtl = LayoutDirection::global(cx).is_rtl();
        div().when(self.queue.is_offered, |el| {
            el.w_full()
                .px(px(8.))
                .flex()
                .flex_wrap()
                .when(rtl, |row| row.flex_row_reverse())
                .child(
                    button("transition-open", t!(transition_open))
                        .on_click(|_, _, cx| show_transitions(cx)),
                )
                .child(
                    button("best-mix", t!(best_mix))
                        .disabled(self.sorting)
                        .on_click(cx.listener(|this, _, _, cx| this.sort(cx))),
                )
                .when(self.queue.can_restore, |row| {
                    row.child(
                        button("restore-order", t!(restore_order))
                            .disabled(self.sorting)
                            .on_click(|_, _, cx| {
                                if let Some(client) = session::client(cx) {
                                    answered(api::restore_order(&client), cx, |answer, cx| {
                                        if !answer.done {
                                            session::toast(t!(automix_ov_sort_mixing), cx);
                                        }
                                    });
                                }
                            }),
                    )
                })
        })
    }
}
