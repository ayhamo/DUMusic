/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! What Settings and the sheets know of the user's own music, held once for all of them.

use crate::{
    api::{self, Client, Request},
    models::fork::own::{Kept, Sources},
    ui::{fork::on_change, session},
};
use gpui_kit::*;
use std::collections::HashSet;

pub(super) struct State {
    pub sources: Sources,
    pub kept: Kept,
    reading_sources: Task<()>,
    reading_kept: Task<()>,
    watching: HashSet<EntityId>,
}

struct Shared(Entity<State>);
impl Global for Shared {}

fn state(cx: &mut App) -> Entity<State> {
    if let Some(shared) = cx.try_global::<Shared>() {
        return shared.0.clone();
    }
    let state = cx.new(|cx| {
        on_change("own-sources", cx, State::read_sources);
        on_change("own-kept", cx, State::read_kept);
        session::on_ready(cx, |state: &mut State, cx| {
            state.read_sources(cx);
            state.read_kept(cx);
        });
        let mut state = State {
            sources: Sources::default(),
            kept: Kept::default(),
            reading_sources: Task::ready(()),
            reading_kept: Task::ready(()),
            watching: HashSet::new(),
        };
        state.read_sources(cx);
        state.read_kept(cx);
        state
    });
    cx.set_global(Shared(state.clone()));
    state
}

/// The state, with the view drawn again each time it changes.
pub(super) fn watch<V: 'static>(cx: &mut Context<V>) -> Entity<State> {
    let (state, view) = (state(cx), cx.entity_id());
    if state.update(cx, |state, _| state.watching.insert(view)) {
        cx.observe(&state, |_, _, cx| cx.notify()).detach();
        let left = state.clone();
        cx.on_release(move |_, cx| {
            left.update(cx, |state, _| state.watching.remove(&view));
        })
        .detach();
    }
    state
}

impl State {
    fn read_sources(&mut self, cx: &mut Context<Self>) {
        self.reading_sources = Self::read(api::fork::own::sources, cx, |state, sources| {
            state.sources = sources;
        });
    }

    fn read_kept(&mut self, cx: &mut Context<Self>) {
        self.reading_kept = Self::read(api::fork::own::kept, cx, |state, kept| state.kept = kept);
    }

    fn read<T: 'static>(
        ask: fn(&Client) -> Request<T>,
        cx: &mut Context<Self>,
        put: fn(&mut Self, T),
    ) -> Task<()> {
        let Some(client) = session::client(cx) else {
            return Task::ready(());
        };
        let request = ask(&client);
        cx.spawn(async move |state, cx| {
            if let Ok(answer) = request.await {
                let _ = state.update(cx, |state, cx| {
                    put(state, answer);
                    cx.notify();
                });
            }
        })
    }
}
