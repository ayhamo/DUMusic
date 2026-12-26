/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Spotify and Apple Music links, handed over by the system or pasted into the search.

use super::{
    Page,
    spotify::{page, trouble_text, words},
};
use crate::{
    api,
    components::top_bar::TopBar,
    models::fork::links::{LinkKind, LinkTarget},
    t,
    ui::{
        nav::{self, Route},
        pages::waiting,
        session,
    },
};
use gpui_kit::*;

/// Whether it is worth asking the server if there is such a link in `text`.
pub(crate) fn may_be(text: &str) -> bool {
    text.to_ascii_lowercase().contains("https://")
}

/// Opens the link in `text`, and does `otherwise` when that is none of these.
pub(crate) fn open_or(text: &str, cx: &mut App, otherwise: impl FnOnce(&mut App) + 'static) {
    let Some(client) = session::client(cx).filter(|_| may_be(text)) else {
        return otherwise(cx);
    };
    let link = api::fork::links::read(&client, text);
    cx.spawn(async move |cx| {
        let link = link.await;
        cx.update(|cx| match link.ok().and_then(|link| link.address) {
            Some(address) => nav::open(Route::Fork(Page::MusicLink(address)), cx),
            None => otherwise(cx),
        });
    })
    .detach();
}

pub(super) fn page_for(address: &str, cx: &mut App) -> Option<AnyView> {
    Some(cx.new(|cx| MusicLink::new(address.to_owned(), cx)).into())
}

/// Stands while the song, album or artist of a link is looked up, and then gives way to it.
struct MusicLink {
    address: String,
    /// Why it leads nowhere, and whether trying again can help.
    failed: Option<(String, bool)>,
    opening: Option<Task<()>>,
}

impl MusicLink {
    fn new(address: String, cx: &mut Context<Self>) -> Self {
        session::on_ready(cx, Self::load);
        let mut page = Self {
            address,
            failed: None,
            opening: None,
        };
        page.load(cx);
        page
    }

    fn load(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        self.failed = None;
        let target = api::fork::links::open(&client, &self.address);
        self.opening = Some(cx.spawn(async move |page, cx| {
            let target = target.await;
            let _ = page.update(cx, |page, cx| {
                match target {
                    Ok(target) => page.arrive(target, cx),
                    Err(error) => {
                        let trouble = api::fork::spotify::trouble(&error);
                        page.fail(trouble_text(trouble), true);
                    }
                }
                cx.notify();
            });
        }));
        cx.notify();
    }

    fn fail(&mut self, why: impl Into<String>, retry: bool) {
        self.failed = Some((why.into(), retry));
    }

    fn arrive(&mut self, target: LinkTarget, cx: &mut Context<Self>) {
        let LinkTarget { kind, id, name } = target;
        let route = match kind {
            LinkKind::Song => return self.play(&id, cx),
            LinkKind::Album => Route::Album(id),
            LinkKind::Artist => Route::Artist(id),
            LinkKind::Songs => Route::Fork(Page::SpotifyList {
                id,
                name,
                link: true,
            }),
            LinkKind::NotFound => return self.fail(t!(link_not_found, name), false),
            LinkKind::Missing => return self.fail(t!(link_missing), false),
            LinkKind::Unsupported => return self.fail(t!(this_link_is_not_supported), false),
        };
        // Whoever has gone on to another page stays there.
        if self.in_front(cx) {
            nav::replace(route, cx);
        }
    }

    fn play(&mut self, id: &str, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let playing = api::search::open_link(&client, id);
        cx.spawn(async move |_, cx| {
            if let Err(error) = playing.await {
                cx.update(|cx| session::fail(error, cx));
            }
        })
        .detach();
        if self.in_front(cx) {
            nav::back(cx);
        }
    }

    fn in_front(&self, cx: &App) -> bool {
        nav::current(cx) == Route::Fork(Page::MusicLink(self.address.clone()))
    }
}

impl Render for MusicLink {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let body = match self.failed.clone() {
            None => waiting("music-link-loading", cx),
            Some((why, false)) => words(why, None, cx),
            Some((why, true)) => words(
                why,
                Some(Box::new(cx.listener(|page, _, _, cx| page.load(cx)))),
                cx,
            ),
        };
        let bar = TopBar::new("music-link-bar", t!(link_opening));
        page("music-link", bar, px(0.), body, cx)
    }
}

#[cfg(test)]
mod tests {
    use super::may_be;

    #[test]
    fn only_a_text_with_a_link_is_asked_about() {
        assert!(may_be("Listen: HTTPS://open.spotify.com/track/1"));
        assert!(!may_be("blinding lights"));
    }
}
