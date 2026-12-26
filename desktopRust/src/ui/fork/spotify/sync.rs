/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The two-way sync: connecting it, choosing what it does, and what it did last.

use super::{follow, history::send, note, page, time, trouble_text};
use crate::{
    api::{self, Client, Request},
    artwork::Artwork,
    components::{
        button::{Button, ButtonKind},
        progress::Progress,
        setting::{SettingGroup, SettingItem},
        text_field::FormField,
        top_bar::TopBar,
    },
    models::fork::spotify::{
        Choice, Choices, ConnectTrouble, Forecast, ListOutcome, Named, Problem, Reason, Report,
        Sync, Trouble,
    },
    t,
    ui::{
        menus, nav,
        pages::{
            BAR, end_of_page, scrollbar, scrolled,
            settings::{
                alert::{Alert, Alerts},
                open_link,
            },
            waiting,
        },
        session,
    },
};
use gpui_kit::*;
use std::collections::BTreeSet;

/// Where Spotify has its users make an app of their own.
const DASHBOARD: &str = "https://developer.spotify.com/dashboard";

pub(crate) struct SpotifySync {
    sync: Option<Sync>,
    /// The choice as it stands on the page; None while it is the saved one.
    draft: Option<Choice>,
    choices: Asked<Choices>,
    forecast: Asked<Forecast>,
    client_id: SharedString,
    /// Whether that is one, once the server has said so.
    valid: Option<bool>,
    checking: Task<()>,
    connecting: Task<()>,
    list: ListState,
    alerts: Entity<Alerts>,
    following: Option<Task<()>>,
}

enum Asked<T> {
    Not,
    Waiting(#[allow(dead_code)] Task<()>),
    There(T),
    Failed(Trouble),
}

impl<T> Asked<T> {
    fn there(&self) -> Option<&T> {
        match self {
            Self::There(answer) => Some(answer),
            _ => None,
        }
    }
    fn waiting(&self) -> bool {
        matches!(self, Self::Waiting(_))
    }
}

impl SpotifySync {
    pub(crate) fn new(cx: &mut Context<Self>) -> Self {
        session::on_ready(cx, Self::read);
        nav::on_shown(cx, |page: &mut Self, cx| {
            if page.following.is_none() {
                page.read(cx);
            }
        });
        let mut page = Self {
            sync: None,
            draft: None,
            choices: Asked::Not,
            forecast: Asked::Not,
            client_id: SharedString::default(),
            valid: None,
            checking: Task::ready(()),
            connecting: Task::ready(()),
            list: ListState::new(3, ListAlignment::Top, px(300.)),
            alerts: cx.new(|_| Alerts::default()),
            following: None,
        };
        page.read(cx);
        page
    }

    fn read(&mut self, cx: &mut Context<Self>) {
        if let Some(client) = session::client(cx) {
            let lines = api::fork::spotify::sync(&client);
            self.following = Some(follow(lines, cx, |page, line, cx| {
                match line {
                    Some(sync) => page.sync = Some(sync),
                    None => page.following = None,
                }
                cx.notify();
            }));
        }
    }

    fn ask<T: 'static>(
        &self,
        request: impl FnOnce(&Client) -> Request<T>,
        put: fn(&mut Self, Asked<T>),
        cx: &mut Context<Self>,
    ) -> Asked<T> {
        let Some(client) = session::client(cx) else {
            return Asked::Not;
        };
        let answer = request(&client);
        Asked::Waiting(cx.spawn(async move |page, cx| {
            let answer = answer.await;
            let _ = page.update(cx, |page, cx| {
                let answer = match answer {
                    Ok(answer) => Asked::There(answer),
                    Err(error) => Asked::Failed(api::fork::spotify::trouble(&error)),
                };
                put(page, answer);
                cx.notify();
            });
        }))
    }

    fn choice(&self) -> Choice {
        let saved = || self.sync.as_ref().map(|sync| sync.choice.clone());
        self.draft.clone().or_else(saved).unwrap_or_default()
    }

    /// A forecast speaks of the choice it was made for, so it goes with that.
    fn change(&mut self, change: impl FnOnce(&mut Choice), cx: &mut Context<Self>) {
        let mut choice = self.choice();
        change(&mut choice);
        self.draft = Some(choice);
        self.forecast = Asked::Not;
        cx.notify();
    }

    fn forget_draft(&mut self) {
        self.draft = None;
        self.forecast = Asked::Not;
    }

    fn typed(&mut self, text: SharedString, cx: &mut Context<Self>) {
        self.client_id = text.trim().to_owned().into();
        self.valid = None;
        if let Some(client) = session::client(cx).filter(|_| !self.client_id.is_empty()) {
            let answer = api::fork::spotify::is_client_id(&client, &self.client_id);
            self.checking = cx.spawn(async move |page, cx| {
                let answer = answer.await;
                let _ = page.update(cx, |page, cx| {
                    page.valid = answer.ok().map(|answer| answer.valid);
                    cx.notify();
                });
            });
        }
        cx.notify();
    }

    fn connect(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let thanks = t!(spotify_sync_connected_page);
        let answer = api::fork::spotify::connect(&client, &self.client_id, thanks);
        self.connecting = cx.spawn(async move |_, cx| {
            let answer = answer.await;
            cx.update(|cx| match answer {
                Ok(page) => {
                    if let Some(address) = page.address {
                        cx.open_url(&address);
                    }
                }
                Err(error) => session::fail(error, cx),
            });
        });
    }

    fn preview(&mut self, cx: &mut Context<Self>) {
        let choice = self.choice();
        self.forecast = self.ask(
            |client| api::fork::spotify::preview(client, &choice),
            |page, answer| page.forecast = answer,
            cx,
        );
        cx.notify();
    }

    fn turn_on(&mut self, cx: &mut Context<Self>) {
        let choice = self.choice();
        send(|client| api::fork::spotify::turn_on(client, &choice), cx);
        self.forecast = Asked::Not;
        cx.notify();
    }

    fn item(&mut self, index: usize, _: &mut Window, cx: &mut Context<Self>) -> AnyElement {
        match (index, &self.sync) {
            (0, _) => div().h(px(BAR)).into_any_element(),
            (1, Some(sync)) => self.cards(sync, cx),
            _ => end_of_page().into_any_element(),
        }
    }

    fn cards(&self, sync: &Sync, cx: &mut Context<Self>) -> AnyElement {
        let mut column = div()
            .w_full()
            .px(px(16.))
            .pb(px(24.))
            .child(line().child(note(t!(spotify_sync_about), cx)));
        if sync.account.is_none() || sync.connection_ended {
            column = column.children(self.setup(sync, cx));
        }
        if let Some(account) = &sync.account {
            if !sync.connection_ended {
                column = column.children(self.choosing(sync, cx));
            }
            column = column.child(self.account(account, sync, cx));
            if sync.running {
                column =
                    column.child(line().child(Progress::linear("spotify-syncing", t!(loading))));
            }
            if let Some(report) = &sync.report {
                column = column.child(self.report(report, !sync.running));
            }
        }
        column.into_any_element()
    }

    fn setup(&self, sync: &Sync, cx: &mut Context<Self>) -> Vec<AnyElement> {
        let address = sync.redirect_address.clone();
        let steps = SettingGroup::new(t!(spotify_sync_setup))
            .row(
                SettingItem::new(
                    "spotify-step-app",
                    t!(spotify_sync_step_app),
                    t!(spotify_sync_step_app_info),
                )
                .on_click(|_, _, cx| open_link(DASHBOARD, cx)),
            )
            .row(
                SettingItem::new(
                    "spotify-step-redirect",
                    t!(spotify_sync_step_redirect),
                    t!(spotify_sync_step_redirect_info, address),
                )
                .on_click(move |_, _, cx| menus::share(address.clone(), cx)),
            )
            .row(SettingItem::new(
                "spotify-step-id",
                t!(spotify_sync_step_id),
                t!(spotify_sync_step_id_info),
            ));
        let typed = cx.weak_entity();
        let field = FormField::new("spotify-client-id", self.client_id.clone())
            .label(t!(spotify_sync_client_id))
            .error(self.valid == Some(false))
            .on_change(move |text, _, cx| {
                let _ = typed.update(cx, |page, cx| page.typed(text, cx));
            });
        let mut parts = vec![
            steps.into_any_element(),
            line().child(field).into_any_element(),
        ];
        if sync.connecting {
            parts.extend([
                line()
                    .child(Progress::linear("spotify-connecting", t!(loading)))
                    .into_any_element(),
                line()
                    .child(note(t!(spotify_sync_connecting), cx))
                    .into_any_element(),
                line()
                    .flex()
                    .child(
                        Button::new("spotify-stop-connecting", t!(cancel))
                            .kind(ButtonKind::Text)
                            .on_click(|_, _, cx| send(api::fork::spotify::stop_connecting, cx)),
                    )
                    .into_any_element(),
            ]);
            return parts;
        }
        let trouble = sync.connect_trouble.map(|trouble| match trouble {
            ConnectTrouble::Refused => t!(spotify_sync_refused),
            ConnectTrouble::PortTaken => t!(spotify_sync_port_taken),
            ConnectTrouble::Failed => t!(spotify_sync_connect_failed),
        });
        parts.extend(trouble.map(|text| line().child(note(text, cx)).into_any_element()));
        parts.push(
            line()
                .flex()
                .child(
                    Button::new("spotify-connect", t!(spotify_sync_connect))
                        .disabled(self.valid != Some(true))
                        .on_click(cx.listener(|page, _, _, cx| page.connect(cx))),
                )
                .into_any_element(),
        );
        parts
    }

    fn choosing(&self, sync: &Sync, cx: &mut Context<Self>) -> Vec<AnyElement> {
        let choice = self.choice();
        let page = cx.weak_entity();
        let switch = |id: &'static str, title, info, on, set: fn(&mut Choice, bool)| {
            let page = page.clone();
            SettingItem::new(id, title, info).switch(on, move |on, _, cx| {
                let _ = page.update(cx, |page, cx| page.change(|choice| set(choice, on), cx));
            })
        };
        let mut what = SettingGroup::new(t!(spotify_sync_what))
            .row(switch(
                "spotify-sync-likes",
                t!(liked_songs),
                t!(spotify_sync_likes_info),
                choice.likes,
                |choice, on| choice.likes = on,
            ))
            .row(switch(
                "spotify-sync-all",
                t!(spotify_sync_all_playlists),
                t!(spotify_sync_all_playlists_info),
                choice.all_playlists,
                |choice, on| choice.all_playlists = on,
            ));
        if !choice.all_playlists {
            what = match self.choices.there() {
                Some(choices) => self.playlists(what, choices, &choice, cx),
                None => what.row(
                    SettingItem::new(
                        "spotify-sync-pick",
                        t!(spotify_sync_pick),
                        t!(
                            spotify_sync_pick_info,
                            choice.spotify_ids.len() + choice.youtube_ids.len()
                        ),
                    )
                    .enabled(!self.choices.waiting())
                    .on_click(cx.listener(|page, _, _, cx| {
                        page.choices = page.ask(
                            api::fork::spotify::choices,
                            |page, answer| page.choices = answer,
                            cx,
                        );
                        cx.notify();
                    })),
                ),
            };
        }
        what = what.row(switch(
            "spotify-sync-removals",
            t!(spotify_sync_removals),
            t!(spotify_sync_removals_info),
            choice.removals,
            |choice, on| choice.removals = on,
        ));
        let mut parts = vec![what.into_any_element()];
        if !choice.all_playlists {
            parts.extend(progress("spotify-choices-loading", &self.choices, cx));
        }
        parts.extend(progress("spotify-forecast-loading", &self.forecast, cx));
        if let Some(forecast) = self.forecast.there() {
            let lines = expected(forecast).into_iter();
            parts.push(
                lines
                    .fold(
                        line().child(note(t!(spotify_sync_forecast), cx).bold()),
                        |part, text| part.child(div().pt(px(6.)).child(note(text, cx))),
                    )
                    .into_any_element(),
            );
            parts.push(
                line()
                    .flex()
                    .child(
                        Button::new("spotify-turn-on", t!(spotify_sync_turn_on))
                            .on_click(cx.listener(|page, _, _, cx| page.turn_on(cx))),
                    )
                    .into_any_element(),
            );
        } else {
            let nothing_new = !choice.any() || choice == sync.choice;
            parts.push(
                line()
                    .flex()
                    .child(
                        Button::new("spotify-preview", t!(spotify_sync_preview))
                            .disabled(nothing_new || self.forecast.waiting())
                            .on_click(cx.listener(|page, _, _, cx| page.preview(cx))),
                    )
                    .into_any_element(),
            );
        }
        parts
    }

    /// A switch for every playlist of both sides.
    fn playlists(
        &self,
        group: SettingGroup,
        choices: &Choices,
        choice: &Choice,
        cx: &mut Context<Self>,
    ) -> SettingGroup {
        type Ids = fn(&mut Choice) -> &mut BTreeSet<String>;
        let row = |side: &'static str, at: usize, list: &Named, from, on, ids: Ids| {
            let (page, id) = (cx.weak_entity(), list.id.clone());
            SettingItem::new((side, at), list.name.clone(), from).switch(on, move |on, _, cx| {
                let _ = page.update(cx, |page, cx| {
                    page.change(
                        |choice| {
                            if on {
                                ids(choice).insert(id.clone());
                            } else {
                                ids(choice).remove(&id);
                            }
                        },
                        cx,
                    );
                });
            })
        };
        let spotify = choices.on_spotify.iter().enumerate().map(|(at, list)| {
            let on = choice.spotify_ids.contains(&list.id);
            row("on-spotify", at, list, t!(spotify), on, |choice| {
                &mut choice.spotify_ids
            })
        });
        let youtube = choices.on_you_tube.iter().enumerate().map(|(at, list)| {
            let on = choice.youtube_ids.contains(&list.id);
            let from = t!(spotify_sync_youtube);
            row("on-youtube", at, list, from, on, |choice| {
                &mut choice.youtube_ids
            })
        });
        spotify.chain(youtube).fold(group, SettingGroup::row)
    }

    fn account(&self, account: &str, sync: &Sync, cx: &mut Context<Self>) -> SettingGroup {
        let mut group = SettingGroup::new(t!(spotify_sync_account, account));
        if sync.choice.any() {
            group = group
                .row(
                    SettingItem::new(
                        "spotify-sync-now",
                        t!(spotify_sync_now),
                        t!(spotify_sync_now_info),
                    )
                    .enabled(!sync.running)
                    .on_click(|_, _, cx| send(api::fork::spotify::sync_now, cx)),
                )
                .row(
                    SettingItem::new("spotify-sync-off", t!(turn_off), t!(spotify_sync_off_info))
                        .on_click(cx.listener(|page, _, _, cx| {
                            page.forget_draft();
                            send(api::fork::spotify::turn_off, cx);
                        })),
                );
        }
        group.row(
            SettingItem::new(
                "spotify-disconnect",
                t!(spotify_sync_disconnect),
                t!(spotify_sync_disconnect_info),
            )
            .on_click(cx.listener(|page, _, _, cx| {
                page.forget_draft();
                page.choices = Asked::Not;
                send(api::fork::spotify::disconnect, cx);
            })),
        )
    }

    fn report(&self, report: &Report, enabled: bool) -> SettingGroup {
        let mut group = SettingGroup::new(t!(spotify_sync_last, time(report.at_ms)));
        if let Some(problem) = report.problem {
            group = group.row(SettingItem::new(
                "spotify-sync-problem",
                t!(spotify_sync),
                problem_text(problem, report),
            ));
            if matches!(
                problem,
                Problem::OtherSpotifyAccount | Problem::OtherYouTubeAccount
            ) {
                group = group.row(
                    SettingItem::new(
                        "spotify-start-over",
                        t!(spotify_sync_start_over),
                        t!(spotify_sync_start_over_info),
                    )
                    .enabled(enabled)
                    .on_click(|_, _, cx| send(api::fork::spotify::start_over, cx)),
                );
            }
        }
        for (at, list) in report.lists.iter().enumerate() {
            let title = match &list.name {
                _ if list.is_likes => t!(liked_songs).to_owned(),
                Some(name) => name.clone(),
                None => t!(playlists).to_owned(),
            };
            group = group.row(SettingItem::new(
                ("spotify-report", at),
                title.clone(),
                done(list),
            ));
            if list.held_removals > 0 {
                let (alerts, list) = (self.alerts.clone(), list.clone());
                group = group.row(
                    SettingItem::new(
                        ("spotify-held", at),
                        t!(spotify_sync_held_title, list.held_removals),
                        t!(spotify_sync_held),
                    )
                    .enabled(enabled)
                    .on_click(move |_, _, cx| {
                        let allowed = list.clone();
                        let alert = Alert::question(
                            title.clone(),
                            t!(spotify_sync_held_confirm, list.held_removals),
                            t!(spotify_sync_held_allow),
                            move |_, cx| {
                                send(
                                    |client| api::fork::spotify::allow_removals(client, &allowed),
                                    cx,
                                );
                            },
                        );
                        alerts.update(cx, |alerts, cx| alerts.show(alert, cx));
                    }),
                );
            }
        }
        group
    }
}

fn line() -> Div {
    div().w_full().px(px(16.)).pt(px(12.))
}

/// That something is on its way, or why it did not come.
fn progress<T>(id: &'static str, asked: &Asked<T>, cx: &App) -> Option<AnyElement> {
    let part = match asked {
        Asked::Waiting(_) => line().child(Progress::linear(id, t!(loading))),
        Asked::Failed(Trouble::SignedOut) => line().child(note(t!(spotify_sync_ended), cx)),
        Asked::Failed(trouble) => line().child(note(trouble_text(*trouble), cx)),
        Asked::Not | Asked::There(_) => return None,
    };
    Some(part.into_any_element())
}

fn problem_text(problem: Problem, report: &Report) -> String {
    match problem {
        Problem::NotConnected => t!(spotify_sync_ended).into(),
        Problem::NotSignedInToYouTube => t!(spotify_sync_youtube_signed_out).into(),
        Problem::OtherSpotifyAccount => t!(spotify_sync_other_spotify).into(),
        Problem::OtherYouTubeAccount => t!(spotify_sync_other_youtube).into(),
        Problem::Paused => t!(spotify_sync_paused, time(report.paused_until_ms)),
        Problem::Failed => t!(spotify_sync_problem_failed).into(),
    }
}

/// What a sync would do, a line for each thing.
fn expected(forecast: &Forecast) -> Vec<String> {
    let mut lines = Vec::new();
    if let Some(likes) = &forecast.likes {
        lines.push(if likes.unreadable {
            t!(spotify_sync_likes_unreadable).into()
        } else {
            t!(
                spotify_sync_forecast_likes,
                likes.on_both,
                likes.only_spotify,
                likes.only_you_tube
            )
        });
    }
    let names = |names: &[String]| names.join(", ");
    let (joined, youtube, spotify) = (
        &forecast.joined,
        &forecast.new_on_you_tube,
        &forecast.new_on_spotify,
    );
    if !joined.is_empty() {
        let count = joined.len();
        lines.push(t!(spotify_sync_forecast_joined, count, names(joined)));
    }
    if !youtube.is_empty() {
        let count = youtube.len();
        lines.push(t!(spotify_sync_forecast_new_youtube, count, names(youtube)));
    }
    if !spotify.is_empty() {
        let count = spotify.len();
        lines.push(t!(spotify_sync_forecast_new_spotify, count, names(spotify)));
    }
    if lines.is_empty() {
        lines.push(t!(spotify_sync_forecast_nothing).into());
    }
    lines
}

/// What a sync did with one list.
fn done(list: &ListOutcome) -> String {
    if let Some(reason) = list.untouched {
        return match reason {
            Reason::PartialListing => t!(spotify_sync_untouched_partial),
            Reason::SuspiciouslyEmpty => t!(spotify_sync_untouched_empty),
            Reason::DeletedByUser => t!(spotify_sync_untouched_deleted),
            Reason::Failed => t!(spotify_sync_untouched_failed),
        }
        .into();
    }
    let mut lines = Vec::new();
    let (spotify, youtube) = (list.added_to_spotify, list.added_to_you_tube);
    if spotify + youtube > 0 {
        lines.push(t!(spotify_sync_report_added, spotify, youtube));
    }
    let (spotify, youtube) = (list.removed_from_spotify, list.removed_from_you_tube);
    if spotify + youtube > 0 {
        lines.push(t!(spotify_sync_report_removed, spotify, youtube));
    }
    let (spotify, youtube) = (list.not_on_spotify, list.not_on_you_tube);
    if spotify + youtube > 0 {
        lines.push(t!(spotify_sync_report_missing, spotify, youtube));
    }
    if list.unfinished {
        lines.push(t!(spotify_sync_report_unfinished).into());
    }
    if lines.is_empty() {
        lines.push(t!(spotify_sync_report_same).into());
    }
    lines.join("\n")
}

impl Render for SpotifySync {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        Artwork::begin(&session::artwork(cx), window, cx);
        let body = if self.sync.is_some() {
            div()
                .size_full()
                .relative()
                .child(list(self.list.clone(), cx.processor(Self::item)).size_full())
                .child(scrollbar("spotify-sync-scrollbar", BAR, &self.list))
                .into_any_element()
        } else {
            waiting("spotify-sync-loading", cx)
        };
        let bar = TopBar::new("spotify-sync-bar", t!(spotify_sync));
        page("spotify-sync", bar, scrolled(&self.list), body, cx).child(self.alerts.clone())
    }
}

#[cfg(test)]
mod tests {
    use super::{Forecast, ListOutcome, Reason, done, expected};
    use crate::t;

    #[test]
    fn a_report_names_only_what_happened() {
        let same = ListOutcome::default();
        assert_eq!(done(&same), t!(spotify_sync_report_same));
        let changed = ListOutcome {
            added_to_you_tube: 2,
            not_on_spotify: 1,
            unfinished: true,
            ..ListOutcome::default()
        };
        let lines = [
            t!(spotify_sync_report_added, 0, 2),
            t!(spotify_sync_report_missing, 1, 0),
            t!(spotify_sync_report_unfinished).into(),
        ];
        assert_eq!(done(&changed), lines.join("\n"));
        let left = ListOutcome {
            untouched: Some(Reason::DeletedByUser),
            ..changed
        };
        assert_eq!(done(&left), t!(spotify_sync_untouched_deleted));
    }

    #[test]
    fn a_forecast_says_so_when_there_is_nothing_to_do() {
        let mut forecast = Forecast {
            likes: None,
            joined: Vec::new(),
            new_on_you_tube: Vec::new(),
            new_on_spotify: Vec::new(),
        };
        assert_eq!(expected(&forecast), [t!(spotify_sync_forecast_nothing)]);
        forecast.new_on_spotify = vec!["a".into(), "b".into()];
        assert_eq!(
            expected(&forecast),
            [t!(spotify_sync_forecast_new_spotify, 2, "a, b")]
        );
    }
}
