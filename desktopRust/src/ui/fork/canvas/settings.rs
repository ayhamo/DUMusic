/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The canvas group of Settings and the order of the sources.

use super::source_name;
use crate::{
    api,
    components::{
        fork::canvas::Note,
        setting::SettingItem,
        sheet::Sheet,
        sheet_lists::{SheetTitle, Source, SourceList},
    },
    models::{fork::canvas::Settings, settings::keys},
    t,
    ui::{
        fork::on_change,
        menus::{Me, Menu, end, show},
        pages::settings::{Alert, Rows, SettingsPage},
        session,
    },
};
use gpui_kit::*;
use std::rc::Rc;

/// What the group shows and the settings themselves do not hold.
struct Known {
    page: WeakEntity<SettingsPage>,
    settings: Settings,
    reading: Task<()>,
}
struct Shared(Entity<Known>);
impl Global for Shared {}

impl Known {
    fn read(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let settings = api::fork::canvas::settings(&client);
        self.reading = cx.spawn(async move |known, cx| {
            let Ok(settings) = settings.await else {
                return;
            };
            let _ = known.update(cx, |known, cx| {
                known.settings = settings;
                let _ = known.page.update(cx, |_, cx| cx.notify());
            });
        });
    }
}

/// Read again for each page of Settings that opens.
fn known(page: &WeakEntity<SettingsPage>, cx: &mut App) -> Settings {
    if cx.try_global::<Shared>().is_none() {
        let known = cx.new(|cx| {
            on_change("canvas", cx, Known::read);
            Known {
                page: WeakEntity::new_invalid(),
                settings: Settings::default(),
                reading: Task::ready(()),
            }
        });
        cx.set_global(Shared(known));
    }
    let known = cx.global::<Shared>().0.clone();
    known.update(cx, |known, cx| {
        if known.page != *page {
            known.page = page.clone();
            known.read(cx);
        }
        known.settings.clone()
    })
}

fn megabytes(count: i64) -> SharedString {
    format!("{count} MB").into()
}

pub(in crate::ui::fork) fn group(
    rows: &Rows,
    _: &SettingsPage,
    cx: &mut Context<SettingsPage>,
) -> AnyElement {
    let settings = known(&rows.page, cx);
    let names: Vec<_> = settings.order.iter().map(|id| source_name(id)).collect();
    let (order, store) = (settings.order.clone(), rows.store.clone());
    let limit = if settings.limits_mb.is_empty() {
        SharedString::default()
    } else {
        megabytes(settings.limit_mb)
    };
    let loops = megabytes(settings.loops_bytes / (1024 * 1024));
    rows.group(t!(canvas))
        .row(rows.switch(
            keys::MUSIC_VIDEO_CANVAS,
            t!(music_video_canvas),
            t!(music_video_canvas_info),
        ))
        .row(
            SettingItem::new("canvas-order", t!(canvas_order), names.join(", ")).on_click(
                move |_, _, cx| {
                    let store = store.clone();
                    let write: Reorder = Rc::new(move |order, cx| {
                        store.update(cx, |store, cx| {
                            store.write(
                                move |client| api::fork::canvas::set_order(client, &order),
                                cx,
                            )
                        });
                    });
                    open_order(order.clone(), write, cx);
                },
            ),
        )
        .row(rows.switch(keys::BEST_PART, t!(best_part), t!(best_part_info)))
        .row(
            SettingItem::new("canvas-limit", t!(canvas_cache_limit), limit).on_click(rows.asks(
                move |rows| {
                    let store = rows.store.clone();
                    let choices: Vec<_> = settings
                        .limits_mb
                        .iter()
                        .map(|&limit| (limit.to_string().into(), megabytes(limit)))
                        .collect();
                    let stored = settings.limit_mb.to_string();
                    rows.pick(
                        &stored,
                        t!(canvas_cache_limit),
                        &choices,
                        move |limit, _, cx| {
                            let limit = limit.parse().unwrap_or_default();
                            store.update(cx, |store, cx| {
                                store.write(
                                    move |client| api::fork::canvas::set_limit(client, limit),
                                    cx,
                                )
                            });
                        },
                    )
                },
            )),
        )
        .row(
            SettingItem::new("canvas-loops", t!(music_video_loops), loops).on_click(rows.asks(
                |rows| {
                    let store = rows.store.clone();
                    Alert::question(t!(clear_music_video_loops), "", t!(clear), move |_, cx| {
                        store.update(cx, |store, cx| {
                            store.write(api::fork::canvas::clear_loops, cx)
                        });
                    })
                },
            )),
        )
        .into_any_element()
}

type Reorder = Rc<dyn Fn(Vec<String>, &mut App)>;

struct OrderSheet {
    me: Me,
    /// Shown at once, ahead of the write.
    order: Vec<String>,
    write: Reorder,
}

fn open_order(order: Vec<String>, write: Reorder, cx: &mut App) {
    show(cx, |me, _| OrderSheet { me, order, write });
}

impl Menu for OrderSheet {
    fn dress(&self, sheet: Sheet, _: &App) -> Sheet {
        sheet.label(t!(canvas_order))
    }
}

impl Render for OrderSheet {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let (me, sheet) = (self.me, cx.weak_entity());
        let rows = self.order.iter().map(|id| Source {
            id: id.clone().into(),
            title: source_name(id).into(),
            subtitle: SharedString::default(),
            on: true,
            enabled: true,
        });
        let reorder = move |from: usize, to: usize, _: &mut Window, cx: &mut App| {
            let _ = sheet.update(cx, |sheet, cx| {
                let row = sheet.order.remove(from);
                sheet.order.insert(to, row);
                (sheet.write)(sheet.order.clone(), cx);
                cx.notify();
            });
        };
        div()
            .id("canvas-order-sheet")
            .child(SheetTitle::new(t!(canvas_order), move |_, cx| me.close(cx)))
            .child(Note {
                text: t!(canvas_order_info).into(),
                side: 20.,
            })
            .child(SourceList::new(rows.collect(), |_, _, _, _| {}, reorder).order_only())
            .child(end())
    }
}
