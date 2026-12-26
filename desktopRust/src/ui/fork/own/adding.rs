/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! Adds a source, or changes one: first its kind, then what that kind needs.

use super::source::kind_label;
use crate::{
    api::{self, Client, Request},
    components::{
        button::{Button, ButtonKind},
        fork::own::{
            SheetBusy, SheetHeading, SheetNote, TakenRow, TextRow, button_room, field_room,
        },
        menu_parts::SheetTitle,
        states::request_message,
        text_field::OutlinedTextField,
    },
    icons::Icon,
    models::fork::own::{Adding, Kind, Login, Source},
    t,
    ui::{
        fork::on_change,
        menus::{Me, Menu, client, end, show},
        session,
    },
};
use gpui_kit::*;

struct AddingSheet {
    me: Me,
    title: SharedString,
    /// What is typed so far. None until a kind is chosen.
    login: Option<Login>,
    /// The folders this PC keeps its music in, to begin with.
    usual: Vec<String>,
    adding: Adding,
    /// Something was asked of the server, so what it says is about this sheet.
    asked: bool,
    /// Plex's page that was opened in the browser.
    shown: Option<String>,
    reading: Task<()>,
}

pub(super) fn open(source: Option<Source>, usual: Vec<String>, cx: &mut App) {
    show(cx, |me, cx| {
        on_change("own-adding", cx, AddingSheet::read);
        // What it began ends with it, and the server forgets what was typed.
        cx.on_release(|_, cx| {
            if let Some(client) = session::client(cx) {
                drop(api::fork::own::stop_adding(&client));
            }
        })
        .detach();
        let title = source.as_ref().map(|source| source.name.clone().into());
        AddingSheet {
            me,
            title: title.unwrap_or_else(|| t!(own_add_source).into()),
            login: source.map(|source| Login {
                kind: source.kind,
                name: source.name,
                address: source.address,
                username: source.username,
                password: String::new(),
                folders: source.folders,
                replaces: Some(source.id),
            }),
            usual,
            adding: Adding::default(),
            asked: false,
            shown: None,
            reading: Task::ready(()),
        }
    });
}

impl AddingSheet {
    fn choose(&mut self, kind: Kind, cx: &mut Context<Self>) {
        let here = kind == Kind::Device;
        self.login = Some(Login {
            kind,
            name: if here { kind_label(kind) } else { "" }.into(),
            address: String::new(),
            username: String::new(),
            password: String::new(),
            folders: if here { self.usual.clone() } else { Vec::new() },
            replaces: None,
        });
        cx.notify();
    }

    fn edit(&mut self, change: impl FnOnce(&mut Login), cx: &mut Context<Self>) {
        if let Some(login) = &mut self.login {
            change(login);
        }
        self.adding.problem = None;
        cx.notify();
    }

    fn read(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx).filter(|_| self.asked) else {
            return;
        };
        let adding = api::fork::own::adding(&client);
        self.reading = cx.spawn(async move |this, cx| {
            if let Ok(adding) = adding.await {
                let _ = this.update(cx, |this, cx| this.told(adding, cx));
            }
        });
    }

    fn told(&mut self, adding: Adding, cx: &mut Context<Self>) {
        if adding.done {
            self.me.close(cx);
        }
        if let Some(page) = &adding.plex_page
            && self.shown.as_ref() != Some(page)
        {
            cx.open_url(page);
            self.shown = Some(page.clone());
        }
        self.adding = adding;
        cx.notify();
    }

    /// Has the server try something. How it goes comes with its changes.
    fn send(
        &mut self,
        request: impl FnOnce(&Client, &Login) -> Request<()>,
        cx: &mut Context<Self>,
    ) {
        let Some(login) = self.login.as_ref().filter(|_| !self.adding.busy) else {
            return;
        };
        let Some(client) = client(cx) else {
            return;
        };
        let request = request(&client, login);
        self.asked = true;
        self.adding.busy = true;
        self.adding.problem = None;
        cx.notify();
        self.reading = cx.spawn(async move |this, cx| {
            let answer = request.await;
            let _ = this.update(cx, |this, cx| match answer {
                Ok(()) => this.read(cx),
                Err(error) => {
                    this.adding.busy = false;
                    this.adding.problem = Some(request_message(error));
                    cx.notify();
                }
            });
        });
    }

    fn save(&mut self, cx: &mut Context<Self>) {
        let nowhere = |login: &Login| login.kind == Kind::Device && login.folders.is_empty();
        if self.login.as_ref().is_some_and(nowhere) {
            self.adding.problem = Some(t!(own_no_folders).into());
            return cx.notify();
        }
        self.send(api::fork::own::save, cx);
    }

    fn pick_folders(&mut self, cx: &mut Context<Self>) {
        let folders = cx.prompt_for_paths(PathPromptOptions {
            files: false,
            directories: true,
            multiple: true,
            prompt: None,
        });
        cx.spawn(async move |this, cx| {
            let answer = folders.await;
            let _ = this.update(cx, |this, cx| match answer {
                Ok(Ok(Some(folders))) => this.edit(
                    |login| {
                        for folder in folders {
                            let folder = folder.display().to_string();
                            if !login.folders.contains(&folder) {
                                login.folders.push(folder);
                            }
                        }
                    },
                    cx,
                ),
                Ok(Err(error)) => session::fail(error, cx),
                _ => {}
            });
        })
        .detach();
    }

    fn field(
        &self,
        id: &'static str,
        value: &str,
        label: &'static str,
        put: fn(&mut Login, String),
        cx: &mut Context<Self>,
    ) -> OutlinedTextField {
        let this = cx.weak_entity();
        OutlinedTextField::new(id, value.to_owned(), label)
            .fill_width()
            .on_change(move |value, _, cx| {
                let _ = this.update(cx, |this, cx| {
                    this.edit(|login| put(login, value.to_string()), cx)
                });
            })
    }

    fn save_button(&self, login: &Login, cx: &mut Context<Self>) -> AnyElement {
        if self.adding.busy {
            return SheetBusy.into_any_element();
        }
        let label = if login.replaces.is_none() {
            t!(own_try_and_add)
        } else {
            t!(own_try_and_save)
        };
        let somewhere = login.kind == Kind::Device || !login.address.trim().is_empty();
        button_room()
            .child(
                Button::new("own-save", label)
                    .kind(ButtonKind::Text)
                    .disabled(login.name.trim().is_empty() || !somewhere)
                    .on_click(cx.listener(|this, _, _, cx| this.save(cx))),
            )
            .into_any_element()
    }

    fn device(&self, login: &Login, cx: &mut Context<Self>) -> Div {
        div()
            .child(SheetHeading(t!(own_folders).into()))
            .children(login.folders.iter().map(|folder| {
                let taken = folder.clone();
                TakenRow::new(
                    format!("own-folder-{folder}"),
                    folder.clone(),
                    Icon::Close,
                    t!(delete),
                    cx.listener(move |this, _, _, cx| {
                        this.edit(|login| login.folders.retain(|it| *it != taken), cx)
                    }),
                )
            }))
            .child(TextRow::new(
                "own-add-folder",
                t!(own_add_folder),
                cx.listener(|this, _, _, cx| this.pick_folders(cx)),
            ))
            .child(self.save_button(login, cx))
    }

    fn server(&self, login: &Login, cx: &mut Context<Self>) -> Div {
        let password = if login.replaces.is_none() {
            t!(password)
        } else {
            t!(own_password_again)
        };
        let address = self
            .field(
                "own-address",
                &login.address,
                t!(own_address),
                |login, value| login.address = value,
                cx,
            )
            .placeholder(login.kind.example());
        let user = self.field(
            "own-user",
            &login.username,
            t!(own_user),
            |login, value| login.username = value,
            cx,
        );
        let password = self
            .field(
                "own-password",
                &login.password,
                password,
                |login, value| login.password = value,
                cx,
            )
            .masked();
        div()
            .child(field_room().child(address))
            .child(field_room().child(user))
            .child(field_room().child(password))
            .child(self.save_button(login, cx))
    }

    /// Plex wants its users to sign in on its own page, so there is no password here.
    fn plex(&self, cx: &mut Context<Self>) -> Div {
        let servers = self.adding.plex_servers.as_deref();
        let note = if self.adding.plex_page.is_some() {
            Some(t!(own_plex_waiting))
        } else {
            servers.map(|servers| {
                if servers.is_empty() {
                    t!(own_plex_none)
                } else {
                    t!(own_plex_pick)
                }
            })
        };
        let servers = servers.unwrap_or_default();
        let sign_in = if self.adding.busy {
            Some(SheetBusy.into_any_element())
        } else {
            servers.is_empty().then(|| {
                button_room()
                    .child(
                        Button::new("own-plex-sign-in", t!(own_plex_sign_in))
                            .kind(ButtonKind::Text)
                            .on_click(cx.listener(|this, _, _, cx| {
                                this.send(
                                    |client, login| {
                                        let replaces = login.replaces.as_deref();
                                        api::fork::own::sign_in_to_plex(
                                            client,
                                            &login.name,
                                            replaces,
                                        )
                                    },
                                    cx,
                                )
                            })),
                    )
                    .into_any_element()
            })
        };
        div()
            .children(note.map(SheetNote::new))
            .children(servers.iter().enumerate().map(|(index, server)| {
                TextRow::new(
                    ("own-plex-server", index),
                    server.clone(),
                    cx.listener(move |this, _, _, cx| {
                        this.send(
                            |client, login| {
                                api::fork::own::choose_plex_server(client, index, &login.name)
                            },
                            cx,
                        )
                    }),
                )
            }))
            .children(sign_in)
    }
}

impl Menu for AddingSheet {}

impl Render for AddingSheet {
    fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let me = self.me;
        let form = match &self.login {
            None => div().children(Kind::ALL.map(|kind| {
                TextRow::new(
                    ("own-kind", kind as usize),
                    kind_label(kind),
                    cx.listener(move |this, _, _, cx| this.choose(kind, cx)),
                )
            })),
            Some(login) => {
                let name = self.field(
                    "own-name",
                    &login.name,
                    t!(own_name),
                    |login, value| login.name = value,
                    cx,
                );
                div()
                    .child(field_room().child(name))
                    .child(match login.kind {
                        Kind::Device => self.device(login, cx),
                        Kind::Plex => self.plex(cx),
                        _ => self.server(login, cx),
                    })
            }
        };
        div()
            .id("own-adding")
            .child(SheetTitle::new(self.title.clone(), move |_, _, cx| {
                me.close(cx)
            }))
            .child(form)
            .children(self.adding.problem.clone().map(SheetNote::problem))
            .child(end())
    }
}
