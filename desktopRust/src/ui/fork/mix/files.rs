/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use super::answered;
use crate::{
    api::{
        Client, Request,
        fork::mix::{self as api, Pair},
    },
    components::dialog::{AlertDialog, DialogAction},
    models::fork::mix::{Import, ImportState, Imported},
    t,
    ui::{pages::settings::pick_file, session},
};
use gpui_kit::*;
use std::path::PathBuf;

/// What an imported file did or would do.
#[derive(Default)]
pub(super) struct MixFiles {
    imported: Option<Imported>,
    /// The file read last has songs to play.
    pub(super) has_songs: bool,
    open: bool,
    /// The file came through the overview, which says itself what became of it.
    inline: bool,
    /// What the overview says of the last file.
    pub(super) said: Option<SharedString>,
}

/// Asks for a file and reads it.
pub(super) fn import(cx: &mut App) {
    pick(false, cx);
}

/// The same from the overview.
pub(super) fn import_here(cx: &mut App) {
    pick(true, cx);
}

fn pick(inline: bool, cx: &mut App) {
    pick_file(cx, move |path, cx| {
        let path = path.to_string_lossy().into_owned();
        ask(inline, false, cx, move |client| api::import(client, &path));
    });
}

/// `replaced`: the saved mixes that differ are replaced by this.
fn ask(
    inline: bool,
    replaced: bool,
    cx: &mut App,
    request: impl FnOnce(&Client) -> Request<Import>,
) {
    let Some(client) = session::client(cx) else {
        return;
    };
    answered(request(&client), cx, move |import, cx| {
        let file = match import.imported {
            None => return say(inline, t!(mix_files_cannot_read), cx),
            Some(file) if file.state == ImportState::Failed => {
                return say(inline, t!(mix_files_cannot_save), cx);
            }
            Some(file) => file,
        };
        let files = super::mix(cx).files.clone();
        files.update(cx, |files, cx| {
            files.has_songs = file.has_songs && file.state != ImportState::Refused;
            files.inline = inline;
            files.open = !inline || file.state == ImportState::Asks;
            files.said = (inline && !files.open).then(|| became(&file, replaced).into());
            files.imported = Some(file);
            cx.notify();
        });
    });
}

fn say(inline: bool, what: &'static str, cx: &mut App) {
    if inline {
        let files = super::mix(cx).files.clone();
        files.update(cx, |files, cx| {
            files.said = Some(what.into());
            files.open = false;
            cx.notify();
        });
    } else {
        session::toast(what, cx);
    }
}

/// What an imported file did, in a line.
fn became(file: &Imported, replaced: bool) -> String {
    if let Some(refused) = &file.refused {
        return refused.clone();
    }
    let differ = file.changes.len() as u32;
    let new = file.new + if replaced { differ } else { 0 };
    let mut parts = vec![t!(automix_ov_imported, new)];
    if file.same > 0 {
        parts.push(t!(automix_ov_already_saved, file.same));
    }
    if differ > 0 && !replaced {
        parts.push(t!(automix_ov_kept_mine, differ));
    }
    parts.extend(file.notes.iter().cloned());
    parts.join(" · ")
}

/// Puts the songs of the file read last in the queue.
pub(super) fn play(cx: &mut App) {
    if let Some(client) = session::client(cx) {
        answered(api::play(&client, t!(mix_files)), cx, |(), _| {});
    }
}

/// Asks where to and saves all mixes there.
pub(super) fn export(cx: &mut App) {
    save(None, all_name(), false, cx);
}

/// The same from the overview.
pub(super) fn export_here(cx: &mut App) {
    save(None, all_name(), true, cx);
}

/// Asks where to and saves only the mix of these two songs there.
pub(super) fn export_pair(pair: Pair, titles: [&str; 2], cx: &mut App) {
    let name = format!("{}-{}.json", slug(titles[0]), slug(titles[1]));
    save(Some(pair), name, true, cx);
}

fn all_name() -> String {
    format!("mixes-{}.json", crate::i18n::figures::today())
}

/// A title as a part of a file's name: only its letters and digits.
fn slug(title: &str) -> String {
    let lower = title.to_lowercase();
    let short: String = lower
        .chars()
        .filter(|it| it.is_alphanumeric())
        .take(24)
        .collect();
    if short.is_empty() {
        "song".to_owned()
    } else {
        short
    }
}

fn save(pair: Option<Pair>, name: String, inline: bool, cx: &mut App) {
    let home = std::env::home_dir().unwrap_or_default();
    let downloads = home.join("Downloads");
    let folder: PathBuf = if downloads.is_dir() { downloads } else { home };
    let chosen = cx.prompt_for_new_path(&folder, Some(&name));
    cx.spawn(async move |cx| {
        let path = match chosen.await {
            Ok(Ok(Some(path))) => path,
            Ok(Err(error)) => {
                cx.update(|cx| session::fail(error, cx));
                return;
            }
            _ => return,
        };
        cx.update(|cx| {
            let Some(client) = session::client(cx) else {
                return;
            };
            let request = api::export(&client, &path.to_string_lossy(), pair.as_ref());
            answered(request, cx, move |answer, cx| {
                let said = match answer.exported {
                    Some(true) => t!(mix_files_saved),
                    Some(false) => t!(mix_files_none),
                    None => t!(mix_files_cannot_save),
                };
                say(inline, said, cx);
            });
        });
    })
    .detach();
}

fn lines(file: &Imported) -> Vec<String> {
    if let Some(refused) = &file.refused {
        return vec![refused.clone()];
    }
    let mut lines = vec![t!(mix_files_new, file.new), t!(mix_files_same, file.same)];
    if file.state == ImportState::Asks {
        lines.push(t!(mix_files_replace_question).to_owned());
        lines.extend(file.changes.iter().cloned());
    }
    lines.extend(file.notes.iter().cloned());
    lines
}

impl MixFiles {
    fn close(&mut self, cx: &mut Context<Self>) {
        self.open = false;
        cx.notify();
    }
}

impl Render for MixFiles {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let Some(file) = &self.imported else {
            return div();
        };
        let title = file
            .name
            .clone()
            .unwrap_or_else(|| t!(mix_files).to_owned());
        let close = cx.listener(|this, (): &(), _, cx| this.close(cx));
        let dialog = AlertDialog::new("mix-files", title)
            .open(self.open)
            .on_dismiss(move |window, cx| close(&(), window, cx))
            .text(lines(file).join("\n"));
        let inline = self.inline;
        let save = |label: &'static str, replace: bool| {
            DialogAction::new(label, move |_, cx| {
                ask(inline, replace, cx, move |client| {
                    api::save(client, replace)
                });
            })
        };
        let dialog = if file.state == ImportState::Asks {
            dialog
                .action(save(t!(mix_files_keep), false))
                .action(save(t!(mix_files_replace), true))
        } else {
            let done = cx.listener(|this, (): &(), _, cx| this.close(cx));
            let dialog = dialog.action(DialogAction::new(t!(ok), move |window, cx| {
                done(&(), window, cx);
            }));
            if file.has_songs {
                let played = cx.listener(|this, (): &(), _, cx| {
                    play(cx);
                    this.close(cx);
                });
                dialog.action(DialogAction::new(t!(mix_files_play), move |window, cx| {
                    played(&(), window, cx);
                }))
            } else {
                dialog
            }
        };
        div().child(dialog)
    }
}

#[cfg(test)]
mod tests {
    use super::{ImportState, Imported, became, lines, slug};

    #[test]
    fn what_would_change_is_named_only_while_it_is_asked() {
        let mut file = Imported {
            state: ImportState::Asks,
            name: None,
            refused: None,
            new: 2,
            same: 1,
            changes: vec!["change".into()],
            notes: vec!["note".into()],
            has_songs: true,
        };
        assert_eq!(lines(&file).len(), 5);
        file.state = ImportState::Saved;
        assert_eq!(lines(&file).len(), 3);
        assert_eq!(became(&file, false).matches(" · ").count(), 3);
        assert!(became(&file, true).contains('3'), "one replaced, two new");
        file.refused = Some("why".into());
        assert_eq!(lines(&file), ["why"]);
        assert_eq!(became(&file, true), "why");
    }

    #[test]
    fn a_file_is_named_after_the_songs() {
        assert_eq!(slug("Night Drive (Remix)"), "nightdriveremix");
        assert_eq!(slug("نور"), "نور");
        assert_eq!(slug("?!"), "song");
        assert_eq!(slug(&"long ".repeat(40)).chars().count(), 24);
    }
}
