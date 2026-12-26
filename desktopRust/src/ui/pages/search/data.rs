/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
 */

//! What the page has asked for and been told (SearchViewModel). The Kotlin keeps one for as long as the app runs, so a
//! page opened again finds the kind, the results and the moods of the last.

use crate::{
    api::{self, Client, Request},
    i18n::{Key, keys},
    models::fork::own_library::HitKind, // fork
    models::search::{Categories, CategoryCover, Found, Suggestions},
    ui::fork::own_library::OwnSearch, // fork
    ui::session,
};
use gpui_kit::*;
use std::{collections::HashMap, rc::Rc, time::Duration};

#[derive(Clone, Copy, Debug, PartialEq)]
pub(super) enum Kind {
    All,
    Songs,
    Videos,
    Albums,
    Artists,
    Playlists,
    FeaturedPlaylists,
    Podcasts,
}

impl Kind {
    pub const ALL: [Self; 8] = [
        Self::All,
        Self::Songs,
        Self::Videos,
        Self::Albums,
        Self::Artists,
        Self::Playlists,
        Self::FeaturedPlaylists,
        Self::Podcasts,
    ];
    pub fn name(self) -> Key {
        match self {
            Self::All => keys::all,
            Self::Songs => keys::songs,
            Self::Videos => keys::videos,
            Self::Albums => keys::albums,
            Self::Artists => keys::artists,
            Self::Playlists => keys::playlists,
            Self::FeaturedPlaylists => keys::featured_playlists,
            Self::Podcasts => keys::podcasts,
        }
    }
    // fork
    pub fn own(self) -> HitKind {
        match self {
            Self::All => HitKind::All,
            Self::Songs => HitKind::Songs,
            Self::Albums => HitKind::Albums,
            Self::Artists => HitKind::Artists,
            _ => HitKind::Other,
        }
    }
    // end fork
    fn find(self, client: &Client, query: &str) -> Request<Vec<Found>> {
        match self {
            // All of them together have no route of their own.
            Self::All | Self::Songs => api::search::songs(client, query),
            Self::Videos => api::search::videos(client, query),
            Self::Albums => api::search::albums(client, query),
            Self::Artists => api::search::artists(client, query),
            Self::Playlists => api::search::playlists(client, query),
            Self::FeaturedPlaylists => api::search::featured_playlists(client, query),
            Self::Podcasts => api::search::podcasts(client, query),
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub(super) enum Status {
    Empty,
    Loading,
    Success,
    Error,
}

pub(super) struct SearchData {
    pub kind: Kind,
    pub status: Status,
    pub own: Entity<OwnSearch>, // fork
    results: [Rc<Vec<Found>>; 8],
    // fork: what was searched for last, for which kinds that was answered, and which kind is being asked for
    query: String,
    answered: [bool; 8],
    asking: Option<Kind>,
    // end fork
    pub suggestions: Rc<Suggestions>,
    pub history: Rc<Vec<String>>,
    pub categories: Option<Rc<Categories>>,
    /// The covers of moods and genres, and who has asked for one.
    covers: HashMap<String, SharedString>,
    asked: HashMap<String, Task<()>>,
    // Each of these holds the one question of its kind that still counts: the next one put in its place forgets it.
    searching: Option<Task<()>>,
    suggesting: Option<Task<()>>,
    remembering: Option<Task<()>>,
    _moods: Option<Task<()>>,
}

/// How long the typing has to pause before YouTube is asked.
const TYPING: Duration = Duration::from_millis(300); // fork

struct Kept(Entity<SearchData>);
impl Global for Kept {}

pub(super) fn kept(cx: &mut App) -> Entity<SearchData> {
    if let Some(kept) = cx.try_global::<Kept>() {
        return kept.0.clone();
    }
    let data = cx.new(SearchData::new);
    cx.set_global(Kept(data.clone()));
    data
}

impl SearchData {
    fn new(cx: &mut Context<Self>) -> Self {
        session::on_ready(cx, Self::begin);
        let mut data = Self {
            kind: Kind::All,
            status: Status::Empty,
            own: cx.new(|_| OwnSearch::default()), // fork
            results: Default::default(),
            // fork
            query: String::new(),
            answered: [false; 8],
            asking: None,
            // end fork
            suggestions: Rc::default(),
            history: Rc::default(),
            categories: None,
            covers: HashMap::new(),
            asked: HashMap::new(),
            searching: None,
            suggesting: None,
            remembering: None,
            _moods: None,
        };
        data.begin(cx);
        data
    }

    fn begin(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        self.remembering = Some(cx.spawn({
            let client = client.clone();
            async move |data, cx| read_history(&client, data, cx).await
        }));
        self._moods = Some(cx.spawn(async move |data, cx| {
            // The copy of last time first: the list changes about as often as YouTube invents a mood.
            let kept = api::search::kept_categories(&client);
            let fresh = api::search::categories(&client);
            if let Ok(Some(categories)) = kept.await {
                let _ = data.update(cx, |data, cx| data.show_categories(categories, cx));
            }
            if let Ok(categories) = fresh.await {
                let _ = data.update(cx, |data, cx| data.show_categories(categories, cx));
            }
        }));
    }

    fn show_categories(&mut self, categories: Categories, cx: &mut Context<Self>) {
        if self.categories.as_deref() != Some(&categories) {
            self.categories = Some(Rc::new(categories));
            cx.notify();
        }
    }

    pub fn cover(&self, params: &str) -> Option<SharedString> {
        self.covers.get(params).cloned()
    }

    pub fn asked_cover(&self, params: &str) -> bool {
        self.asked.contains_key(params)
    }

    /// A tile asks for its cover once it can be seen, and nobody asks twice.
    pub fn ask_cover(&mut self, params: &str, cx: &mut Context<Self>) {
        if self.asked_cover(params) {
            return;
        }
        let Some(client) = session::client(cx) else {
            return;
        };
        let request = api::search::category_cover(&client, params);
        let key = params.to_owned();
        let task = cx.spawn(async move |data, cx| {
            if let Ok(CategoryCover { url: Some(url) }) = request.await {
                let _ = data.update(cx, |data, cx| {
                    data.covers.insert(key, url.into());
                    cx.notify();
                });
            }
        });
        self.asked.insert(params.into(), task);
    }

    pub fn results(&self) -> Rc<Vec<Found>> {
        self.results[self.kind as usize].clone()
    }

    pub fn pick(&mut self, kind: Kind, cx: &mut Context<Self>) {
        self.kind = kind;
        // fork: a kind without an answer is asked for, unless all of them are on their way
        let known = self.answered[kind as usize] || self.asking == Some(Kind::All);
        if !self.query.is_empty() && !known && self.asking != Some(kind) {
            let query = self.query.clone();
            return self.search(&query, cx);
        }
        if self.answered[kind as usize] && self.asking.is_some_and(|asked| asked != Kind::All) {
            self.searching = None;
            self.asking = None;
        }
        if self.asking.is_none() && self.answered[kind as usize] {
            self.status = Status::Success;
        }
        // end fork
        cx.notify();
    }

    /// YouTube's guesses at what is being written; until they come, those for the text before stay.
    pub fn suggest(&mut self, query: &str, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        // fork
        if query.is_empty() {
            self.suggesting = None;
            self.suggestions = Rc::default();
            return cx.notify();
        }
        let query = query.to_owned();
        // end fork
        self.suggesting = Some(cx.spawn(async move |data, cx| {
            cx.background_executor().timer(TYPING).await; // fork
            let request = api::search::suggestions(&client, &query); // fork: only once the typing pauses
            if let Ok(suggestions) = request.await {
                let _ = data.update(cx, |data, cx| {
                    data.suggestions = Rc::new(suggestions);
                    cx.notify();
                });
            }
        }));
    }

    /// Puts `query` at the top of the history.
    pub fn remember(&mut self, query: &str, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let saved = api::search::remember(&client, query);
        self.remembering = Some(cx.spawn(async move |data, cx| {
            if saved.await.is_ok() {
                read_history(&client, data, cx).await;
            }
        }));
    }

    pub fn forget(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let cleared = api::search::clear_history(&client);
        self.remembering = Some(cx.spawn(async move |data, cx| {
            let _ = cleared.await;
            // SearchViewModel.kt:204.
            cx.background_executor().timer(Duration::from_secs(1)).await;
            read_history(&client, data, cx).await;
        }));
    }

    /// Searches for the kind that is picked.
    pub fn search(&mut self, query: &str, cx: &mut Context<Self>) {
        let kind = self.kind;
        if kind == Kind::All {
            return self.search_all(query, cx);
        }
        self.own.update(cx, |own, cx| own.search(query, cx)); // fork
        let Some(client) = self.start(query, cx) else {
            return;
        };
        let request = kind.find(&client, query);
        self.searching = Some(cx.spawn(async move |data, cx| {
            let answer = request.await;
            // fork: the kind picked stays, as another one starts its own search
            let _ = data.update(cx, |data, cx| data.answer(vec![(kind, answer.ok())], cx));
        }));
    }

    /// Searches for everything at once. A kind that fails is only missing from it.
    fn search_all(&mut self, query: &str, cx: &mut Context<Self>) {
        self.own.update(cx, |own, cx| own.search(query, cx)); // fork
        let Some(client) = self.start(query, cx) else {
            return;
        };
        let requests = KINDS.map(|kind| (kind, kind.find(&client, query)));
        self.searching = Some(cx.spawn(async move |data, cx| {
            // fork
            let mut answers = Vec::with_capacity(requests.len());
            for (kind, request) in requests {
                answers.push((kind, request.await.ok()));
            }
            let _ = data.update(cx, |data, cx| data.answer(answers, cx));
            // end fork
        }));
    }

    // fork
    /// Keeps what was found. Only when no kind was answered has the search failed.
    fn answer(&mut self, answers: Vec<(Kind, Option<Vec<Found>>)>, cx: &mut Context<Self>) {
        let all = self.asking.take() == Some(Kind::All);
        for (kind, found) in answers {
            if let Some(found) = found {
                self.results[kind as usize] = Rc::new(found);
                self.answered[kind as usize] = true;
            }
        }
        if all && self.answered.contains(&true) {
            self.results[Kind::All as usize] = Rc::new(mixed(&self.results));
            self.answered[Kind::All as usize] = true;
        }
        self.status = if self.answered[self.kind as usize] {
            Status::Success
        } else {
            Status::Error
        };
        cx.notify();
    }
    // end fork

    fn start(&mut self, query: &str, cx: &mut Context<Self>) -> Option<Client> {
        self.searching = None;
        // fork: nothing of an older search stays, but this one's other kinds do
        if self.query != query || self.kind == Kind::All {
            self.query = query.to_owned();
            self.results = Default::default();
            self.answered = [false; 8];
        }
        // end fork
        let client = session::client(cx);
        self.asking = client.is_some().then_some(self.kind); // fork
        self.status = if client.is_some() {
            Status::Loading
        } else {
            Status::Error
        };
        cx.notify();
        client
    }
}

const KINDS: [Kind; 7] = [
    Kind::Songs,
    Kind::Videos,
    Kind::Albums,
    Kind::Artists,
    Kind::Playlists,
    Kind::FeaturedPlaylists,
    Kind::Podcasts,
];

async fn read_history(client: &Client, data: WeakEntity<SearchData>, cx: &mut AsyncApp) {
    if let Ok(history) = api::search::history(client).await {
        let _ = data.update(cx, |data, cx| {
            data.history = Rc::new(history);
            cx.notify();
        });
    }
}

/// "All": the first three artists, then every kind whole.
fn mixed(results: &[Rc<Vec<Found>>; 8]) -> Vec<Found> {
    let of = |kind: Kind| results[kind as usize].iter();
    of(Kind::Artists)
        .take(3)
        .chain(of(Kind::Songs))
        .chain(of(Kind::Videos))
        .chain(of(Kind::Albums))
        .chain(of(Kind::Playlists))
        .chain(of(Kind::FeaturedPlaylists))
        .chain(of(Kind::Podcasts))
        .cloned()
        .collect()
}

#[cfg(test)]
mod tests {
    use super::{Found, Kind, mixed};
    use crate::models::search::Artist;

    #[test]
    fn everything_starts_with_three_artists_and_keeps_each_kind_whole() {
        let results = |artists: usize| {
            Kind::ALL
                .map(|kind| {
                    let count = match kind {
                        Kind::All => 0,
                        Kind::Artists => artists,
                        _ => 4,
                    };
                    (0..count)
                        .map(|index| {
                            Found::Artist(Artist {
                                id: format!("{kind:?}{index}"),
                                name: String::new(),
                                artwork: None,
                            })
                        })
                        .collect::<Vec<_>>()
                })
                .map(std::rc::Rc::new)
        };
        let order = |artists| {
            mixed(&results(artists))
                .into_iter()
                .map(|found| match found {
                    Found::Artist(artist) => artist.id,
                    _ => unreachable!(),
                })
                .collect::<Vec<_>>()
        };
        let mut expected: Vec<String> = Vec::new();
        for (kind, count) in [
            ("Artists", 3),
            ("Songs", 4),
            ("Videos", 4),
            ("Albums", 4),
            ("Playlists", 4),
            ("FeaturedPlaylists", 4),
            ("Podcasts", 4),
        ] {
            expected.extend((0..count).map(|index| format!("{kind}{index}")));
        }
        assert_eq!(order(5), expected);
        assert_eq!(order(3), expected);
        assert_eq!(order(2), [&expected[..2], &expected[3..]].concat());
    }
}
