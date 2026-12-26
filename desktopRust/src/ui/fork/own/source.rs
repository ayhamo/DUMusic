/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What can be done with one source.

use super::{adding, state};
use crate::{
    api,
    components::{
        dialog::{AlertDialog, DialogAction},
        fork::own::SheetNote,
        menu_parts::SheetTitle,
        sheet::SheetRow,
    },
    icons::Icon,
    models::fork::own::{Kind, Source},
    t,
    ui::menus::{Me, Menu, end, post, post_for, show},
};
use gpui_kit::*;

pub(super) fn kind_label(kind: Kind) -> &'static str {
    match kind {
        Kind::Device => t!(own_kind_device),
        Kind::WebDav => t!(own_kind_webdav),
        Kind::Smb => t!(own_kind_smb),
        Kind::Navidrome => t!(own_kind_navidrome),
        Kind::Jellyfin => "Jellyfin",
        Kind::Emby => "Emby",
        Kind::Plex => "Plex",
    }
}

/// How it is, or where it is when nothing is the matter.
pub(super) fn summary(source: &Source) -> SharedString {
    if source.needs_login {
        t!(own_sign_in_again).into()
    } else if source.scanning && source.scan_total > 0 {
        t!(own_scanning, source.scanned, source.scan_total).into()
    } else if source.scanning {
        t!(own_listing).into()
    } else if let Some(problem) = &source.problem {
        problem.clone().into()
    } else if source.skipped_folders > 0 {
        t!(own_skipped_folders, source.skipped_folders).into()
    } else if source.kind == Kind::Device && !source.folders.is_empty() {
        source.folders.join(", ").into()
    } else if !source.address.is_empty() {
        format!("{} · {}", kind_label(source.kind), source.address).into()
    } else {
        kind_label(source.kind).into()
    }
}

struct SourceSheet {
    me: Me,
    id: String,
    state: Entity<state::State>,
    /// It has just answered.
    answered: bool,
    removing: bool,
}

pub(super) fn open(id: String, cx: &mut App) {
    show(cx, |me, cx| SourceSheet {
        me,
        id,
        state: state::watch(cx),
        answered: false,
        removing: false,
    });
}

impl SourceSheet {
    fn check(&mut self, cx: &mut Context<Self>) {
        self.answered = false;
        cx.notify();
        let this = cx.weak_entity();
        post_for(
            |client| api::fork::own::check(client, &self.id),
            cx,
            move |answer, cx| {
                let _ = this.update(cx, |this, cx| {
                    this.answered = answer.good;
                    cx.notify();
                });
            },
        );
    }

    fn edit(&mut self, source: &Source, cx: &mut Context<Self>) {
        let folders = self.state.read(cx).sources.music_folders.clone();
        self.me.close(cx);
        adding::open(Some(source.clone()), folders, cx);
    }

    fn ask(&mut self, removing: bool, cx: &mut Context<Self>) {
        self.removing = removing;
        cx.notify();
    }

    fn question(&self, name: &str, cx: &mut Context<Self>) -> AlertDialog {
        let this = cx.weak_entity();
        let dismiss = move |cx: &mut App| {
            let _ = this.update(cx, |this, cx| this.ask(false, cx));
        };
        let (cancel, yes) = (dismiss.clone(), dismiss.clone());
        let (me, id) = (self.me, self.id.clone());
        AlertDialog::new("own-remove-question", t!(own_remove_ask, name))
            .open(self.removing)
            .text(t!(own_remove_info))
            .on_dismiss(move |_, cx| dismiss(cx))
            .action(DialogAction::new(t!(cancel), move |_, cx| cancel(cx)))
            .action(DialogAction::new(t!(own_remove), move |_, cx| {
                yes(cx);
                post(|client| api::fork::own::remove(client, &id), cx, |_| {});
                me.close(cx);
            }))
    }
}

impl Menu for SourceSheet {}

impl Render for SourceSheet {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let me = self.me;
        let sources = &self.state.read(cx).sources.sources;
        let source = sources.iter().find(|source| source.id == self.id).cloned();
        let sheet = div().id("own-source");
        // It has been removed, and the sheet is on its way out.
        let Some(source) = source else {
            return sheet.child(end());
        };
        let said = if self.answered && source.problem.is_none() {
            t!(own_check_good).into()
        } else {
            summary(&source)
        };
        let look = if source.scans {
            Some(
                SheetRow::new("own-look-again", Icon::Refresh, t!(own_look_again))
                    .disabled(source.scanning)
                    .on_click(cx.listener(|this, _, _, cx| {
                        post(|client| api::fork::own::scan(client, &this.id), cx, |_| {});
                    })),
            )
        } else {
            (!source.needs_login).then(|| {
                SheetRow::new("own-check", Icon::Refresh, t!(own_check))
                    .on_click(cx.listener(|this, _, _, cx| this.check(cx)))
            })
        };
        let question = self.question(&source.name, cx);
        sheet
            .child(SheetTitle::new(source.name.clone(), move |_, _, cx| {
                me.close(cx)
            }))
            .child(SheetNote::new(said))
            .children(look)
            .child(
                SheetRow::new("own-edit", Icon::Edit, t!(edit))
                    .on_click(cx.listener(move |this, _, _, cx| this.edit(&source, cx))),
            )
            .child(
                SheetRow::new("own-remove", Icon::Delete, t!(own_remove))
                    .on_click(cx.listener(|this, _, _, cx| this.ask(true, cx))),
            )
            .child(end())
            .child(question)
    }
}
