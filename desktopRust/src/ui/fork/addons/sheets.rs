/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The user's add-ons in the order they are asked, and the settings of one of them.

use super::{Book, book, change, watch};
use crate::{
    api::fork::addons as api,
    components::{
        fork::addons::{AddressForm, Choice, note, notice},
        sheet::SheetRow,
        sheet_lists::{SheetTitle, Source, SourceList},
        states::request_message,
    },
    icons::Icon,
    models::fork::addons::{Agent, Limits},
    t,
    ui::{
        menus::{Me, Menu, end, show},
        session,
    },
};
use gpui_kit::{prelude::*, *};
use std::rc::Rc;

struct AddonsSheet {
    me: Me,
    book: Entity<Book>,
    /// Holds the user's key, so it is kept no longer than it takes to add it.
    address: SharedString,
    working: bool,
    said: Option<SharedString>,
    _watch: Task<()>,
    _seen: Subscription,
}

pub(super) fn open(cx: &mut App) {
    show(cx, |me, cx| {
        let book = book(cx);
        AddonsSheet {
            me,
            _watch: watch(cx),
            _seen: cx.observe(&book, |_, _, cx| cx.notify()),
            book,
            address: SharedString::default(),
            working: false,
            said: None,
        }
    });
}

/// The reasons are written to stand inside a sentence.
fn capitalized(text: &str) -> String {
    let mut rest = text.chars();
    let first: String = rest
        .next()
        .into_iter()
        .flat_map(char::to_uppercase)
        .collect();
    first + rest.as_str()
}

impl AddonsSheet {
    fn add(&mut self, cx: &mut Context<Self>) {
        let address = self.address.trim().to_owned();
        if self.working || address.is_empty() {
            return;
        }
        let Some(client) = session::client(cx) else {
            return;
        };
        (self.working, self.said) = (true, None);
        cx.notify();
        let answer = api::add(&client.patient(), &address);
        cx.spawn(async move |sheet, cx| {
            let answer = answer.await;
            let _ = sheet.update(cx, |sheet, cx| {
                sheet.working = false;
                sheet.said = Some(match answer.map(|answer| answer.why) {
                    Ok(None) => {
                        sheet.address = SharedString::default();
                        t!(addons_added).into()
                    }
                    Ok(Some(why)) => capitalized(&why).into(),
                    Err(error) => request_message(error).into(),
                });
                cx.notify();
            });
        })
        .detach();
    }
}

impl Menu for AddonsSheet {}

impl Render for AddonsSheet {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let me = self.me;
        let addons = self.book.read(cx).list();
        let rows: Vec<_> = addons
            .iter()
            .map(|addon| Source {
                id: addon.id.clone().into(),
                title: addon.name.clone().into(),
                subtitle: match &addon.pause {
                    _ if !addon.usable => t!(addons_add_again).into(),
                    Some(pause) => pause.text().into(),
                    None => addon.host.clone().into(),
                },
                on: addon.on(),
                enabled: addon.usable,
            })
            .collect();
        let ids: Rc<[String]> = addons.iter().map(|addon| addon.id.clone()).collect();
        let (switched, moved, opened) = (ids.clone(), self.book.clone(), ids);
        let several = rows.len() > 1;
        let list = SourceList::new(
            rows,
            move |at, on, _, cx| change(|client| api::switch(client, &switched[at], on), cx),
            move |from, to, _, cx| moved.update(cx, |book, cx| book.reorder(from, to, cx)),
        )
        .on_open(move |at, _, cx| open_one(opened[at].clone(), cx));
        let (typing, adding) = (cx.weak_entity(), cx.weak_entity());
        div()
            .id("addons-sheet")
            .child(SheetTitle::new(t!(addons_yours), move |_, cx| me.close(cx)))
            .child(list)
            .children(several.then(|| note(t!(addons_order_info), cx).py(px(8.))))
            .child(AddressForm {
                address: self.address.clone(),
                working: self.working,
                said: self.said.clone(),
                typed: Rc::new(move |text, _, cx| {
                    let _ = typing.update(cx, |sheet, cx| {
                        (sheet.address, sheet.said) = (text, None);
                        cx.notify();
                    });
                }),
                add: Rc::new(move |_, cx| {
                    let _ = adding.update(cx, Self::add);
                }),
            })
            .child(end())
    }
}

struct AddonSheet {
    me: Me,
    book: Entity<Book>,
    id: String,
    /// Remove was pressed once.
    sure: bool,
    _watch: Task<()>,
    _seen: Subscription,
}

fn open_one(id: String, cx: &mut App) {
    let book = book(cx);
    // What it has may have changed since it was added.
    if book.read(cx).addon(&id).is_some_and(|addon| addon.usable)
        && let Some(client) = session::client(cx)
    {
        let asked = api::refresh(&client.patient(), &id);
        cx.spawn(async move |_| {
            let _ = asked.await;
        })
        .detach();
    }
    show(cx, |me, cx| AddonSheet {
        me,
        _watch: watch(cx),
        _seen: cx.observe(&book, |sheet: &mut AddonSheet, book, cx| {
            if book.read(cx).addon(&sheet.id).is_none() {
                let me = sheet.me;
                cx.defer(move |cx| me.close(cx));
            }
            cx.notify();
        }),
        book,
        id,
        sure: false,
    });
}

const LIMITS: [Limits; 4] = [
    Limits::Automatic,
    Limits::Torbox,
    Limits::Gentle,
    Limits::None,
];
const AGENTS: [Agent; 2] = [Agent::Firefox, Agent::Edge];

impl Menu for AddonSheet {}

impl Render for AddonSheet {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let me = self.me;
        let sheet = div().id("addon-sheet");
        let Some(addon) = self.book.read(cx).addon(&self.id).cloned() else {
            return sheet;
        };
        let id = self.id.clone();
        let paused = addon.pause.as_ref().map(|pause| {
            let id = id.clone();
            div().child(notice(pause.text(), cx)).child(
                SheetRow::new("addon-retry", Icon::Refresh, t!(addons_retry))
                    .on_click(move |_, _, cx| change(|client| api::retry(client, &id), cx)),
            )
        });
        let qualities = (!addon.qualities.is_empty()).then(|| {
            let mut labels = vec![SharedString::from(t!(addons_best_quality))];
            labels.extend(addon.qualities.iter().map(|it| it.label.clone().into()));
            let values: Vec<_> = addon.qualities.iter().map(|it| it.value.clone()).collect();
            let picked = match &addon.quality {
                None => Some(0),
                Some(chosen) => values.iter().position(|it| it == chosen).map(|at| at + 1),
            };
            let id = id.clone();
            Choice::new(
                "addon-quality",
                t!(addons_quality),
                labels,
                picked,
                move |at, _, cx| {
                    let value = at.checked_sub(1).map(|at| values[at].as_str());
                    change(|client| api::quality(client, &id, value), cx);
                },
            )
        });
        let limits = {
            let id = id.clone();
            let names = [
                t!(addons_limits_auto),
                "TorBox",
                t!(addons_limits_gentle),
                t!(addons_limits_none),
            ];
            Choice::new(
                "addon-limits",
                t!(addons_limits),
                names.map(SharedString::from).to_vec(),
                LIMITS.iter().position(|limits| *limits == addon.limits),
                move |at, _, cx| change(|client| api::limits(client, &id, LIMITS[at]), cx),
            )
            .info(t!(addons_limits_info))
        };
        let agent = Choice::new(
            "addon-agent",
            t!(addons_agent),
            ["Firefox", "Edge"].map(SharedString::from).to_vec(),
            AGENTS.iter().position(|agent| *agent == addon.agent),
            move |at, _, cx| change(|client| api::agent(client, &id, AGENTS[at]), cx),
        )
        .info(t!(addons_agent_info));
        let remove = if self.sure {
            t!(addons_remove_sure)
        } else {
            t!(addons_remove)
        };
        sheet
            .child(SheetTitle::new(addon.name, move |_, cx| me.close(cx)))
            .child(note(addon.host, cx))
            .children((!addon.usable).then(|| notice(t!(addons_add_again), cx)))
            .children(paused)
            .children(qualities)
            .child(limits)
            .child(agent)
            .child(
                SheetRow::new("addon-remove", Icon::Delete, remove).on_click(cx.listener(
                    |sheet, _, _, cx| {
                        if sheet.sure {
                            change(|client| api::remove(client, &sheet.id), cx);
                        } else {
                            sheet.sure = true;
                            cx.notify();
                        }
                    },
                )),
            )
            .child(end())
    }
}

#[cfg(test)]
mod tests {
    use super::capitalized;

    #[::core::prelude::v1::test]
    fn a_reason_starts_like_a_sentence() {
        assert_eq!(capitalized("no answer from it"), "No answer from it");
        assert_eq!(capitalized("éa"), "Éa");
        assert_eq!(capitalized(""), "");
    }
}
