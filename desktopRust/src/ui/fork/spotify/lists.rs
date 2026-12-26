/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use super::{card, page, trouble_text, words};
use crate::{
    api,
    artwork::Artwork,
    components::{
        Anchor,
        crossfade::{crossfade, layered},
        grid::{Grid, library_columns},
        icon_button::IconButton,
        refresh::RefreshIndicator,
        top_bar::TopBar,
    },
    icons::Icon,
    models::fork::spotify::{Card, Trouble},
    t,
    ui::{
        nav,
        pages::{BAR, end_of_page, scrollbar, scrolled, waiting},
        session,
    },
};
use gpui_kit::{base::LayoutDirection, prelude::*, *};
use std::rc::Rc;

/// The playlists and Liked Songs of the Spotify account.
pub(crate) struct SpotifyLists {
    /// None until they are there.
    cards: Option<Rc<Vec<Card>>>,
    trouble: Option<Trouble>,
    loading: Option<Task<()>>,
    grid: Grid,
    measure: Anchor,
}

#[derive(Clone, Copy, PartialEq)]
enum Shown {
    Waiting,
    Trouble(Trouble),
    None,
    Cards,
}

impl SpotifyLists {
    pub(crate) fn new(cx: &mut Context<Self>) -> Self {
        session::on_ready(cx, Self::load);
        nav::on_shown(cx, |page: &mut Self, cx| {
            if page.cards.is_none() && page.loading.is_none() {
                page.load(cx);
            }
        });
        let mut page = Self {
            cards: None,
            trouble: None,
            loading: None,
            grid: Grid::default(),
            measure: Anchor::default(),
        };
        page.load(cx);
        page
    }

    fn load(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let request = api::fork::spotify::lists(&client);
        self.trouble = None;
        self.loading = Some(cx.spawn(async move |page, cx| {
            let answer = request.await;
            let _ = page.update(cx, |page, cx| {
                page.loading = None;
                match answer {
                    Ok(cards) => page.cards = Some(Rc::new(cards.lists)),
                    Err(error) => page.trouble = Some(api::fork::spotify::trouble(&error)),
                }
                cx.notify();
            });
        }));
        cx.notify();
    }

    fn cards(&mut self, width: f32) -> AnyElement {
        let cards = self.cards.clone().unwrap_or_default();
        let columns = library_columns(width);
        let cell = width / columns as f32;
        let count = cards.len();
        let rows = count.div_ceil(columns);
        self.grid.lay(
            std::iter::once(1)
                .chain((0..rows).map(|row| columns.min(count - row * columns)))
                .chain([1]),
            cell + 50.,
        );
        let list = list(self.grid.list.clone(), move |index, _, cx| {
            let Some(row) = index.checked_sub(1) else {
                return div().h(px(BAR)).into_any_element();
            };
            if row == rows {
                return end_of_page().into_any_element();
            }
            let first = row * columns;
            div()
                .w_full()
                .flex()
                .items_start()
                .when(LayoutDirection::global(cx).is_rtl(), |d| {
                    d.flex_row_reverse()
                })
                .children(
                    (first..(first + columns).min(count))
                        .map(|at| card(("spotify-list", at), &cards[at], cx).fill(cell)),
                )
                .into_any_element()
        });
        div()
            .size_full()
            .relative()
            .child(list.size_full())
            .child(scrollbar("spotify-lists-scrollbar", BAR, &self.grid.list))
            .into_any_element()
    }
}

impl Render for SpotifyLists {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        Artwork::begin(&session::artwork(cx), window, cx);
        let shown = match (self.trouble, &self.cards) {
            (Some(trouble), _) => Shown::Trouble(trouble),
            (None, None) => Shown::Waiting,
            (None, Some(cards)) if cards.is_empty() => Shown::None,
            (None, Some(_)) => Shown::Cards,
        };
        let width = self
            .measure
            .bounds()
            .map_or(0., |bounds| bounds.size.width.into());
        let offset = if shown == Shown::Cards {
            scrolled(&self.grid.list)
        } else {
            px(0.)
        };
        let layers = crossfade("spotify-lists-body", shown, 300, window, cx);
        let body = layered(layers, |shown| match shown {
            Shown::Waiting => waiting("spotify-lists-loading", cx),
            Shown::Trouble(trouble) => words(
                trouble_text(trouble),
                Some(Box::new(cx.listener(|page, _, _, cx| page.load(cx)))),
                cx,
            ),
            Shown::None => words(t!(spotify_no_playlists), None, cx),
            Shown::Cards if width > 0. => self.cards(width),
            Shown::Cards => div().into_any_element(),
        });
        let refresh = IconButton::new("spotify-refresh", Icon::Refresh, t!(retry))
            .disabled(self.loading.is_some())
            .on_click(cx.listener(|page, _, _, cx| page.load(cx)));
        let bar = TopBar::new("spotify-lists-bar", t!(spotify_playlists)).action(refresh);
        page("spotify-lists", bar, offset, body.into_any_element(), cx)
            .child(self.measure.measure())
            .child(RefreshIndicator::new(
                "spotify-lists-refreshing",
                BAR,
                80.,
                self.loading.is_some() && self.cards.is_some(),
            ))
    }
}
