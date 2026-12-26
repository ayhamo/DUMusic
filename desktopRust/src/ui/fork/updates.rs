/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The two rows about updates in the About group, where there is an updater.

use super::on_change;
use crate::{
    api::{Client, fork::updates as api},
    components::setting::{SettingGroup, SettingItem},
    models::{
        fork::updates::{Step, Update},
        settings::keys,
    },
    t,
    ui::{pages::settings::Rows, session},
};
use gpui_kit::*;

#[derive(Default)]
pub(crate) struct Updates {
    state: Option<Update>,
    reading: Option<Task<()>>,
}

struct Shared(Entity<Updates>);
impl Global for Shared {}

impl Updates {
    fn read_again(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let state = api::state(&client);
        self.reading = Some(cx.spawn(async move |updates, cx| {
            let Ok(state) = state.await else { return };
            let _ = updates.update(cx, |updates, cx| {
                if updates.state != state {
                    updates.state = state;
                    cx.notify();
                }
            });
        }));
    }
}

pub(crate) fn updates(cx: &mut App) -> Entity<Updates> {
    if let Some(shared) = cx.try_global::<Shared>() {
        return shared.0.clone();
    }
    let updates = cx.new(|cx| {
        session::on_ready(cx, Updates::read_again);
        on_change("updates", cx, Updates::read_again);
        let mut updates = Updates::default();
        updates.read_again(cx);
        updates
    });
    cx.set_global(Shared(updates.clone()));
    updates
}

/// The window has reached a server: this version may stay.
pub(crate) fn started(client: &Client, cx: &App) {
    let told = api::started(client);
    cx.background_executor()
        .spawn(async move {
            if let Err(error) = told.await {
                eprintln!("Couldn't tell the server that the window is there: {error:#}");
            }
        })
        .detach();
}

pub(crate) fn rows(group: SettingGroup, rows: &Rows, cx: &App) -> SettingGroup {
    let shared = cx.try_global::<Shared>();
    let Some(update) = shared.and_then(|shared| shared.0.read(cx).state.clone()) else {
        return group;
    };
    group
        .row(rows.switch(
            keys::AUTO_UPDATE,
            t!(auto_check_for_update),
            t!(fork_update_auto_description),
        ))
        .row(
            SettingItem::new("fork-check-update", t!(check_for_update), said(&update)).on_click(
                |_, _, cx| {
                    let Some(client) = session::client(cx) else {
                        return;
                    };
                    let asked = api::check(&client);
                    cx.spawn(async move |cx| {
                        if let Err(error) = asked.await {
                            cx.update(|cx| session::fail(error, cx));
                        }
                    })
                    .detach();
                },
            ),
        )
}

fn said(update: &Update) -> String {
    let version = update.version.as_str();
    match update.step {
        Step::Idle => t!(fork_update_idle).into(),
        Step::Checking => t!(checking).into(),
        Step::Newest => t!(fork_update_newest).into(),
        Step::Downloading => {
            let percent = format!("{}%", update.percent);
            t!(fork_update_downloading, version, percent)
        }
        Step::Ready => t!(fork_update_ready, version),
        Step::Failed => t!(fork_update_failed).into(),
    }
}

#[cfg(test)]
mod tests {
    use super::{Step, Update, said};

    #[test]
    fn a_download_says_its_version_and_how_far_it_is() {
        let update = Update {
            step: Step::Downloading,
            version: "2.11.0".into(),
            percent: 40,
        };
        let said = said(&update);
        assert!(said.contains("2.11.0") && said.contains("40%"), "{said}");
    }
}
