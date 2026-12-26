/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use super::{Wanted, correct, follow, note, page, time};
use crate::{
    api::{self, Client, Request},
    artwork::Artwork,
    components::{
        media_row::{MediaRow, RowKind},
        progress::Progress,
        setting::{SettingGroup, SettingItem},
        top_bar::TopBar,
    },
    models::fork::spotify::{History, Import, Outcome},
    t,
    ui::{
        nav,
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
use std::path::PathBuf;

/// Where Spotify gives out what it knows of an account.
const PRIVACY: &str = "https://www.spotify.com/account/privacy/";

/// The bar's row and everything over the songs without a match.
const LEAD: usize = 2;

/// The listening history out of Spotify's data download.
pub(crate) struct SpotifyHistory {
    history: Option<History>,
    list: ListState,
    alerts: Entity<Alerts>,
    following: Option<Task<()>>,
    choosing: Task<()>,
}

impl SpotifyHistory {
    pub(crate) fn new(cx: &mut Context<Self>) -> Self {
        session::on_ready(cx, Self::read);
        nav::on_shown(cx, |page: &mut Self, cx| {
            if page.following.is_none() {
                page.read(cx);
            }
        });
        let mut page = Self {
            history: None,
            list: ListState::new(LEAD + 1, ListAlignment::Top, px(300.)),
            alerts: cx.new(|_| Alerts::default()),
            following: None,
            choosing: Task::ready(()),
        };
        page.read(cx);
        page
    }

    fn read(&mut self, cx: &mut Context<Self>) {
        if let Some(client) = session::client(cx) {
            let lines = api::fork::spotify::history(&client);
            self.following = Some(follow(lines, cx, Self::put));
        }
    }

    fn put(&mut self, line: Option<History>, cx: &mut Context<Self>) {
        let Some(line) = line else {
            self.following = None;
            return;
        };
        let songs = |history: &History| history.unmatched.len();
        let before = self.history.as_ref().map_or(0, songs);
        let after = songs(&line);
        if after != before {
            let kept = before.min(after);
            self.list.splice(LEAD + kept..LEAD + before, after - kept);
        }
        self.history = Some(line);
        cx.notify();
    }

    /// The system's own dialog for the files, which the server then reads where they are.
    fn choose(&mut self, cx: &mut Context<Self>) {
        let files = cx.prompt_for_paths(PathPromptOptions {
            files: true,
            directories: false,
            multiple: true,
            prompt: None,
        });
        self.choosing = cx.spawn(async move |_, cx| {
            let answer = files.await;
            cx.update(|cx| match answer {
                Ok(Ok(Some(files))) if !files.is_empty() => import(files, cx),
                Ok(Err(error)) => session::fail(error, cx),
                _ => {}
            });
        });
    }

    fn item(&mut self, index: usize, _: &mut Window, cx: &mut Context<Self>) -> AnyElement {
        let Some(history) = &self.history else {
            return div().into_any_element();
        };
        match index {
            0 => div().h(px(BAR)).into_any_element(),
            1 => self.lead(history, cx),
            _ => match history.unmatched.get(index - LEAD) {
                Some(song) => {
                    let plays = t!(spotify_history_plays, song.plays);
                    let subtitle = if song.artists.is_empty() {
                        plays
                    } else {
                        format!("{} · {plays}", song.artists)
                    };
                    let row = ("spotify-unmatched", index);
                    let song = song.clone();
                    MediaRow::new(row, RowKind::Song, song.title.clone())
                        .subtitle(subtitle)
                        .on_open(move |_, _, cx| {
                            let wanted = Wanted {
                                key: song.key.clone(),
                                title: song.title.clone(),
                                artists: song.artists.clone(),
                                chosen: song.guess_id.clone(),
                            };
                            correct::open(wanted, cx);
                        })
                        .into_any_element()
                }
                None => end_of_page().into_any_element(),
            },
        }
    }

    fn lead(&self, history: &History, cx: &mut Context<Self>) -> AnyElement {
        let busy = history.busy();
        let line = || div().px(px(16.)).pt(px(12.));
        let files = SettingGroup::new(t!(spotify_history_import))
            .row(
                SettingItem::new(
                    "spotify-history-get",
                    t!(spotify_history_get),
                    t!(spotify_history_get_info),
                )
                .on_click(|_, _, cx| open_link(PRIVACY, cx)),
            )
            .row(
                SettingItem::new(
                    "spotify-history-choose",
                    t!(spotify_history_choose),
                    t!(spotify_history_choose_info),
                )
                .enabled(!busy)
                .on_click(cx.listener(|page, _, _, cx| page.choose(cx))),
            )
            .footer(note(t!(spotify_history_note), cx));
        let imports = history.imports.iter().fold(
            SettingGroup::new(t!(spotify_history_imports)),
            |group, import| group.row(self.import(import, !busy)),
        );
        div()
            .w_full()
            .px(px(16.))
            .pb(px(12.))
            .child(files)
            .children(
                busy.then(|| {
                    line().child(Progress::linear("spotify-history-progress", t!(loading)))
                }),
            )
            .children(status(history).map(|text| line().child(note(text, cx))))
            .children((history.songs_to_find > 0).then(|| {
                line().child(note(t!(spotify_history_finding, history.songs_to_find), cx))
            }))
            .children((!history.imports.is_empty()).then_some(imports))
            .children((!history.unmatched.is_empty()).then(|| {
                line()
                    .pt(px(24.))
                    .child(note(t!(spotify_history_unmatched), cx))
            }))
            .into_any_element()
    }

    fn import(&self, import: &Import, enabled: bool) -> SettingItem {
        let title = format!("{} · {}", time(import.started_at_ms), import.files);
        let (id, added, alerts) = (import.id, import.added, self.alerts.clone());
        SettingItem::new(("spotify-import", id as u64), title, summary(import))
            .enabled(enabled)
            .on_click(move |_, _, cx| {
                let alert = Alert::question(
                    t!(spotify_history_undo_title),
                    t!(spotify_history_undo_info, added),
                    t!(spotify_history_undo),
                    move |_, cx| send(|client| api::fork::spotify::undo(client, id), cx),
                );
                alerts.update(cx, |alerts, cx| alerts.show(alert, cx));
            })
    }
}

fn import(files: Vec<PathBuf>, cx: &mut App) {
    send(|client| api::fork::spotify::import(client, &files), cx);
}

/// Asks for something whose outcome the page's own line brings.
pub(super) fn send(request: impl FnOnce(&Client) -> Request<()>, cx: &mut App) {
    let Some(client) = session::client(cx) else {
        return;
    };
    let answer = request(&client);
    cx.spawn(async move |cx| {
        if let Err(error) = answer.await {
            cx.update(|cx| session::fail(error, cx));
        }
    })
    .detach();
}

fn status(history: &History) -> Option<String> {
    if let Some(reading) = history.reading {
        return Some(t!(spotify_history_reading, reading.read, reading.added));
    }
    if history.undoing {
        return Some(t!(spotify_history_undoing).into());
    }
    let outcome = match history.outcome? {
        Outcome::Imported => t!(spotify_history_imported),
        Outcome::NothingNew => t!(spotify_history_nothing_new),
        Outcome::NoHistory => t!(spotify_history_none),
        Outcome::Failed => t!(spotify_history_failed),
        Outcome::Undone => t!(spotify_history_undone),
        Outcome::UndoFailed => t!(spotify_history_undo_failed),
    };
    Some(outcome.into())
}

fn summary(import: &Import) -> String {
    let mut lines = vec![t!(
        spotify_history_counts,
        import.counted,
        import.waiting,
        import.too_short
    )];
    if import.already_there > 0 {
        lines.push(t!(spotify_history_already, import.already_there));
    }
    if !import.damaged_files.is_empty() {
        lines.push(t!(spotify_history_damaged, import.damaged_files.join(", ")));
    }
    lines.join("\n")
}

impl Render for SpotifyHistory {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        Artwork::begin(&session::artwork(cx), window, cx);
        let body = if self.history.is_some() {
            div()
                .size_full()
                .relative()
                .child(list(self.list.clone(), cx.processor(Self::item)).size_full())
                .child(scrollbar("spotify-history-scrollbar", BAR, &self.list))
                .into_any_element()
        } else {
            waiting("spotify-history-loading", cx)
        };
        let bar = TopBar::new("spotify-history-bar", t!(spotify_history));
        page("spotify-history", bar, scrolled(&self.list), body, cx).child(self.alerts.clone())
    }
}

#[cfg(test)]
mod tests {
    use super::{Import, summary};
    use crate::t;

    #[test]
    fn an_import_says_only_what_it_has_to_say() {
        let mut import = Import {
            counted: 7,
            waiting: 2,
            too_short: 1,
            ..Import::default()
        };
        assert_eq!(summary(&import), t!(spotify_history_counts, 7, 2, 1));
        import.already_there = 3;
        import.damaged_files = vec!["a.json".into(), "b.json".into()];
        let lines = [
            t!(spotify_history_counts, 7, 2, 1),
            t!(spotify_history_already, 3),
            t!(spotify_history_damaged, "a.json, b.json"),
        ];
        assert_eq!(summary(&import), lines.join("\n"));
    }
}
