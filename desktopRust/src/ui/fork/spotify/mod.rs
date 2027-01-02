/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Spotify's playlists and mixes, played from YouTube Music, the imported history and the two-way sync.

mod chip;
mod correct;
mod history;
mod list;
mod lists;
mod settings;
mod shelf;
mod sync;

pub(crate) use chip::SpotifyChip;
pub(super) use history::SpotifyHistory;
pub(super) use list::SpotifyList;
pub(super) use lists::SpotifyLists;
pub(super) use settings::group;
pub use shelf::MadeForYou;
pub(super) use sync::SpotifySync;

use super::Page;
use crate::{
    api::Lines,
    components::{
        button::Button,
        glow::theme_glow,
        media_card::{CardKind, MediaCard},
        text::Text,
        top_bar::TopBar,
    },
    models::fork::spotify::{Card, Trouble},
    t,
    theme::{Theme, typography::Role},
    ui::{
        nav::{self, Route},
        pages::picture,
    },
};
use gpui_kit::{base::TestSupportExt as _, prelude::FluentBuilder as _, *};
use jiff::{Timestamp, ZonedDateTime, tz::TimeZone};

/// What the sheet that corrects a match has to know of the song.
struct Wanted {
    key: String,
    title: String,
    artists: String,
    /// The one it plays as now.
    chosen: Option<String>,
}

pub(super) fn trouble_text(trouble: Trouble) -> &'static str {
    match trouble {
        Trouble::SignedOut => t!(spotify_trouble_signed_out),
        Trouble::TooManyRequests => t!(spotify_trouble_too_many),
        Trouble::Offline => t!(spotify_trouble_offline),
        Trouble::CutShort => t!(spotify_trouble_cut),
        Trouble::Other => t!(spotify_trouble_other),
    }
}

/// As the app writes it on the phone too: 2026-12-23 16:05.
fn time(ms: i64) -> String {
    time_in(ms, TimeZone::system())
}

fn time_in(ms: i64, zone: TimeZone) -> String {
    Timestamp::from_millisecond(ms).map_or_else(
        |_| String::new(),
        |at| {
            ZonedDateTime::new(at, zone)
                .strftime("%Y-%m-%d %H:%M")
                .to_string()
        },
    )
}

/// Hands every line on, and None once the server sends no more.
fn follow<V: 'static, T: 'static>(
    lines: Lines<T>,
    cx: &mut Context<V>,
    put: fn(&mut V, Option<T>, &mut Context<V>),
) -> Task<()> {
    cx.spawn(async move |view, cx| {
        loop {
            let line = lines.next().await;
            let over = line.is_none();
            if view.update(cx, |view, cx| put(view, line, cx)).is_err() || over {
                return;
            }
        }
    })
}

fn note(text: impl Into<SharedString>, cx: &App) -> Text {
    Text::new(text)
        .role(Role::BodyMedium)
        .color(Theme::current(cx).scheme.on_surface_variant)
}

/// Words in the middle of a page that has nothing else to show, with a button to try again where that can help.
pub(super) fn words(
    text: impl Into<SharedString>,
    retry: Option<Box<dyn Fn(&ClickEvent, &mut Window, &mut App)>>,
    cx: &App,
) -> AnyElement {
    div()
        .size_full()
        .p(px(24.))
        .flex()
        .flex_col()
        .items_center()
        .justify_center()
        .gap(px(16.))
        .child(note(text, cx).align(TextAlign::Center))
        .children(retry.map(|retry| Button::new("retry", t!(retry)).on_click(retry)))
        .into_any_element()
}

/// A page of ours: the bar over what scrolls under it.
pub(super) fn page(
    id: &'static str,
    bar: TopBar,
    scrolled: Pixels,
    body: AnyElement,
    cx: &App,
) -> impl IntoElement + ParentElement + use<> {
    let background = Theme::current(cx).scheme.background;
    div()
        .id(id)
        .test_support()
        .size_full()
        .relative()
        .child(theme_glow(scrolled, cx))
        .child(div().absolute().inset_0().child(body))
        .child(
            div().absolute().top_0().left_0().right_0().child(
                bar.tint(background, 0.3)
                    .scrolled(scrolled > px(0.))
                    .back(|_, _, cx| nav::back(cx)),
            ),
        )
}

fn card(id: impl Into<ElementId>, card: &Card, cx: &App) -> MediaCard {
    let name = if card.is_liked_songs {
        t!(liked_songs).to_owned()
    } else {
        card.name.clone()
    };
    let kind = if card.image_url.is_some() {
        CardKind::Collection
    } else {
        CardKind::TitledCollection
    };
    let route = Route::Fork(Page::SpotifyList {
        id: card.id.clone(),
        name: name.clone(),
        link: false,
    });
    MediaCard::new(id, kind, name)
        .when_some(card.owner.clone(), MediaCard::subtitle)
        .artwork(picture(card.image_url.as_deref(), cx))
        .on_open(move |_, _, cx| nav::open(route.clone(), cx))
}

#[cfg(test)]
mod tests {
    use super::time_in;
    use jiff::tz::{TimeZone, offset};

    #[test]
    fn a_time_is_written_in_the_users_zone() {
        let zone = TimeZone::fixed(offset(1));
        assert_eq!(time_in(1_798_038_300_000, zone), "2026-12-23 16:05");
    }
}
