/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Asks whether to go on with what another device played. Nothing starts without a press.

use crate::{
    api::{self, Client, Request},
    components::dialog::{AlertDialog, DialogAction},
    models::fork::own::Offer,
    t,
    ui::{fork::on_change, session},
};
use gpui_kit::*;

pub(crate) struct Resume {
    /// What was offered last, which the dialog goes on showing while it leaves.
    offer: Option<Offer>,
    open: bool,
    reading: Task<()>,
}

struct Shared(Entity<Resume>);
impl Global for Shared {}

/// The dialog, which stands over everything.
pub(crate) fn offer(cx: &mut App) -> Entity<Resume> {
    if let Some(shared) = cx.try_global::<Shared>() {
        return shared.0.clone();
    }
    let resume = cx.new(|cx| {
        on_change("own-continue", cx, Resume::read);
        Resume {
            offer: None,
            open: false,
            reading: Task::ready(()),
        }
    });
    cx.set_global(Shared(resume.clone()));
    resume
}

/// Each time the app comes to the front. What is found is told as a change.
pub(crate) fn look(cx: &mut App) {
    if let Some(client) = session::client(cx) {
        drop(api::fork::own::look_elsewhere(&client));
    }
}

impl Resume {
    fn read(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let answer = api::fork::own::elsewhere(&client);
        self.reading = cx.spawn(async move |this, cx| {
            if let Ok(answer) = answer.await {
                let _ = this.update(cx, |this, cx| {
                    this.open = answer.offer.is_some();
                    if answer.offer.is_some() {
                        this.offer = answer.offer;
                    }
                    cx.notify();
                });
            }
        });
    }

    fn answer(&mut self, answer: fn(&Client) -> Request<()>, cx: &mut Context<Self>) {
        self.open = false;
        cx.notify();
        if let Some(client) = session::client(cx) {
            let request = answer(&client);
            cx.spawn(async move |_, cx| {
                if let Err(error) = request.await {
                    cx.update(|cx| session::fail(error, cx));
                }
            })
            .detach();
        }
    }
}

impl Render for Resume {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let this = cx.weak_entity();
        let answers = |answer: fn(&Client) -> Request<()>| {
            let this = this.clone();
            move |_: &mut Window, cx: &mut App| {
                let _ = this.update(cx, |this, cx| this.answer(answer, cx));
            }
        };
        let text = self.offer.as_ref().map_or_else(String::new, |offer| {
            t!(own_continue_offer, offer.title, offer.time, offer.songs)
        });
        AlertDialog::new("own-continue-offer", t!(own_continue_title))
            .open(self.open)
            .text(text)
            .on_dismiss(answers(api::fork::own::stay_here))
            .action(DialogAction::new(
                t!(own_continue_no),
                answers(api::fork::own::stay_here),
            ))
            .action(DialogAction::new(
                t!(own_continue_yes),
                answers(api::fork::own::go_on),
            ))
    }
}
