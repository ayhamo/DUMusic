/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
use super::answered;
use crate::{
    api::{Client, Request, fork::mix as api},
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
    open: bool,
}

/// Asks for a file and reads it.
pub(super) fn import(cx: &mut App) {
    pick_file(cx, |path, cx| {
        let path = path.to_string_lossy().into_owned();
        ask(cx, move |client| api::import(client, &path));
    });
}

fn ask(cx: &mut App, request: impl FnOnce(&Client) -> Request<Import>) {
    let Some(client) = session::client(cx) else {
        return;
    };
    answered(request(&client), cx, |import, cx| match import.imported {
        None => session::toast(t!(mix_files_cannot_read), cx),
        Some(file) if file.state == ImportState::Failed => {
            session::toast(t!(mix_files_cannot_save), cx);
        }
        Some(file) => {
            let files = super::mix(cx).files.clone();
            files.update(cx, |files, cx| {
                files.imported = Some(file);
                files.open = true;
                cx.notify();
            });
        }
    });
}

/// Asks where to and saves all mixes there.
pub(super) fn export(cx: &mut App) {
    let home = std::env::home_dir().unwrap_or_default();
    let downloads = home.join("Downloads");
    let folder: PathBuf = if downloads.is_dir() { downloads } else { home };
    let chosen = cx.prompt_for_new_path(&folder, Some("mixes.json"));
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
            let request = api::export(&client, &path.to_string_lossy());
            answered(request, cx, |answer, cx| {
                let said = match answer.exported {
                    Some(true) => t!(mix_files_saved),
                    Some(false) => t!(mix_files_none),
                    None => t!(mix_files_cannot_save),
                };
                session::toast(said, cx);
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
        let save = |label: &'static str, replace: bool| {
            DialogAction::new(label, move |_, cx| {
                ask(cx, move |client| api::save(client, replace));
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
                    if let Some(client) = session::client(cx) {
                        answered(api::play(&client, t!(mix_files)), cx, |(), _| {});
                    }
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
    use super::{ImportState, Imported, lines};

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
        file.refused = Some("why".into());
        assert_eq!(lines(&file), ["why"]);
    }
}
