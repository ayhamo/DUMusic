/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Add-ons: their group in Settings, their sheets, and their rows in the menu of the song playing.

mod menu;
mod sheets;
mod source;

pub(in crate::ui) use menu::MenuRows;

use crate::{
    api::{Client, Request, fork::addons as api},
    components::setting::SettingItem,
    models::fork::addons::{Addon, Saving},
    t,
    ui::{
        menus,
        pages::settings::{Rows, SettingsPage},
        session,
    },
};
use gpui_kit::*;
use std::{rc::Rc, time::Duration};

/// The add-ons and the file being saved as the server has them, for all that shows them.
#[derive(Default)]
struct Book {
    /// None until the server has answered once.
    addons: Option<Rc<Vec<Addon>>>,
    saving: Saving,
    reading: Option<Task<()>>,
    /// The page of Settings that is told of changes.
    page: Option<WeakEntity<SettingsPage>>,
}

struct Shared(Entity<Book>);
impl Global for Shared {}

fn book(cx: &mut App) -> Entity<Book> {
    if let Some(book) = cx.try_global::<Shared>() {
        return book.0.clone();
    }
    let book = cx.new(|cx| {
        super::on_change("addons", cx, Book::read);
        session::on_ready(cx, Book::read);
        cx.observe_self(|book, cx| {
            if let Some(page) = &book.page {
                let _ = page.update(cx, |_, cx| cx.notify());
            }
        })
        .detach();
        let mut book = Book::default();
        book.read(cx);
        book
    });
    cx.set_global(Shared(book.clone()));
    book
}

impl Book {
    fn read(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let (addons, saving) = (api::list(&client), api::saving(&client));
        self.reading = Some(cx.spawn(async move |book, cx| {
            let (addons, saving) = (addons.await, saving.await);
            let _ = book.update(cx, |book, cx| {
                let addons = addons.ok().map(Rc::new).or(book.addons.clone());
                let saving = saving.unwrap_or_else(|_| book.saving.clone());
                if addons != book.addons || saving != book.saving {
                    (book.addons, book.saving) = (addons, saving);
                    cx.notify();
                }
            });
        }));
    }

    fn list(&self) -> &[Addon] {
        self.addons.as_ref().map_or(&[], |addons| addons)
    }

    fn addon(&self, id: &str) -> Option<&Addon> {
        self.list().iter().find(|addon| addon.id == id)
    }

    /// Shown in their new places at once, not when the server has answered.
    fn reorder(&mut self, from: usize, to: usize, cx: &mut Context<Self>) {
        let mut addons = self.list().to_vec();
        if from >= addons.len() || to >= addons.len() {
            return;
        }
        let moved = addons.remove(from);
        addons.insert(to, moved);
        let ids: Vec<_> = addons.iter().map(|addon| addon.id.clone()).collect();
        self.addons = Some(Rc::new(addons));
        // An answer from before would put them back.
        self.reading = None;
        cx.notify();
        cx.defer(move |cx| change(|client| api::order(client, &ids), cx));
    }
}

/// Changes something, and shows what is so then.
fn change(request: impl FnOnce(&Client) -> Request<()>, cx: &mut App) {
    menus::post(request, cx, |cx| book(cx).update(cx, Book::read));
}

/// How long an add-on is left alone changes with time alone, so what shows it asks again.
fn watch(cx: &mut App) -> Task<()> {
    let book = book(cx).downgrade();
    cx.spawn(async move |cx| {
        loop {
            cx.background_executor().timer(Duration::from_secs(1)).await;
            if book.update(cx, Book::read).is_err() {
                return;
            }
        }
    })
}

pub(super) fn settings(
    rows: &Rows,
    _: &SettingsPage,
    cx: &mut Context<SettingsPage>,
) -> AnyElement {
    let book = book(cx);
    let page = cx.weak_entity();
    book.update(cx, |book, _| book.page = Some(page));
    let addons = book.read(cx).list();
    let on: Vec<_> = addons.iter().filter(|addon| addon.on()).collect();
    let subtitle: SharedString = if addons.is_empty() {
        t!(addons_info).into()
    } else if on.is_empty() {
        t!(addons_all_off).into()
    } else {
        let names: Vec<_> = on.iter().map(|addon| addon.name.as_str()).collect();
        names.join(", ").into()
    };
    rows.group(t!(addons))
        .row(
            SettingItem::new("addons-yours", t!(addons_yours), subtitle)
                .on_click(|_, _, cx| sheets::open(cx)),
        )
        .into_any_element()
}
