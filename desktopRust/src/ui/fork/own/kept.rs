/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What is kept offline, and how much room it takes.

use super::state;
use crate::{
    api,
    components::{
        fork::own::{SheetNote, TakenRow},
        menu_parts::SheetTitle,
        sheet::SheetRow,
    },
    icons::Icon,
    models::fork::own::{Kept, KeptList},
    t,
    ui::menus::{Me, Menu, end, post, show},
};
use gpui_kit::*;

/// "12 of 40 songs, 340 MB", and what is in the way when the rest is not coming.
pub(super) fn summary(kept: &Kept) -> SharedString {
    if kept.lists.is_empty() {
        return t!(own_kept_info).into();
    }
    let count = t!(own_kept_count, kept.have, kept.wanted, kept.size);
    let note = match kept.waiting.as_deref() {
        _ if kept.whole => None,
        Some("Network") => Some(t!(own_kept_wait_network)),
        Some("Wifi") => Some(t!(own_kept_wait_wifi)),
        Some(_) => Some(t!(own_kept_wait_offline)),
        None => kept.problem.as_deref(),
    };
    match note {
        Some(note) => format!("{count}. {note}").into(),
        None => count.into(),
    }
}

fn of_list(list: &KeptList) -> SharedString {
    let count = t!(own_kept_count, list.have, list.wanted, list.size);
    if list.gone {
        format!("{count}. {}", t!(own_kept_gone)).into()
    } else {
        count.into()
    }
}

struct KeptSheet {
    me: Me,
    state: Entity<state::State>,
}

pub(super) fn open(cx: &mut App) {
    show(cx, |me, cx| KeptSheet {
        me,
        state: state::watch(cx),
    });
}

impl Menu for KeptSheet {}

impl Render for KeptSheet {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let me = self.me;
        let kept = &self.state.read(cx).kept;
        let rows = kept.lists.iter().map(|list| {
            let key = list.key.clone();
            TakenRow::new(
                format!("own-kept-{key}"),
                of_list(list),
                Icon::Delete,
                t!(own_keep_remove),
                move |_, _, cx| {
                    post(|client| api::fork::own::unkeep(client, &key), cx, |_| {});
                },
            )
            .title(list.title.clone())
        });
        let all = (!kept.lists.is_empty()).then(|| {
            div()
                .child(
                    SheetRow::new("own-kept-check", Icon::Refresh, t!(own_kept_check))
                        .disabled(kept.working)
                        .on_click(|_, _, cx| post(api::fork::own::check_kept, cx, |_| {})),
                )
                .child(
                    SheetRow::new("own-kept-remove-all", Icon::Delete, t!(own_kept_remove_all))
                        .on_click(|_, _, cx| post(api::fork::own::unkeep_all, cx, |_| {})),
                )
        });
        div()
            .id("own-kept-sheet")
            .child(SheetTitle::new(t!(own_kept), move |_, _, cx| me.close(cx)))
            .child(SheetNote::new(summary(kept)))
            .children(rows)
            .children(all)
            .child(end())
    }
}
