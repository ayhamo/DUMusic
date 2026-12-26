/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
//! The canvas of the song playing: its sources, another part of its loop, another video.

use super::{close_with, source_name};
use crate::{
    api::{self, Client, Request},
    artwork::{Artwork, Picture},
    components::{
        chip::Chip,
        fork::canvas::{Choices, Note, VideoRow, VideosLoading},
        sheet::{Sheet, SheetRow},
        sheet_lists::{SheetSwitch, SheetTitle},
    },
    icons::Icon,
    models::{
        fork::canvas::{SongCanvas, Video},
        player::format_duration,
    },
    t,
    ui::{
        fork::on_change,
        menus::{Me, Menu, end, post, show},
        session,
    },
};
use gpui_kit::*;
use std::rc::Rc;

enum Videos {
    Closed,
    Loading,
    Failed,
    Ready(Vec<Video>),
}

struct SongCanvasSheet {
    me: Me,
    song: String,
    canvas: Option<SongCanvas>,
    videos: Videos,
    /// The video whose loop is being made, and those that make none.
    trying: Option<String>,
    useless: Vec<String>,
    reading: Task<()>,
    asking: Task<()>,
    _song: Subscription,
}

pub(super) fn open(song: String, cx: &mut App) {
    show(cx, |me, cx| {
        on_change("canvas", cx, SongCanvasSheet::read);
        let mut sheet = SongCanvasSheet {
            _song: close_with(&song, cx, |sheet: &mut SongCanvasSheet, cx| {
                sheet.me.close(cx)
            }),
            me,
            song,
            canvas: None,
            videos: Videos::Closed,
            trying: None,
            useless: Vec::new(),
            reading: Task::ready(()),
            asking: Task::ready(()),
        };
        sheet.read(cx);
        sheet
    });
}

impl SongCanvasSheet {
    fn read(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let canvas = api::fork::canvas::song(&client, &self.song);
        self.reading = cx.spawn(async move |sheet, cx| {
            let canvas = canvas.await;
            let _ = sheet.update(cx, |sheet, cx| {
                match canvas {
                    Ok(canvas) => sheet.canvas = Some(canvas),
                    Err(error) => session::fail(error, cx),
                }
                cx.notify();
            });
        });
    }

    /// Asks for a change, and shows what the server makes of it.
    fn change(&self, change: impl FnOnce(&Client, &str) -> Request<()>, cx: &mut Context<Self>) {
        let sheet = cx.weak_entity();
        post(
            |client| change(client, &self.song),
            cx,
            move |cx| {
                let _ = sheet.update(cx, Self::read);
            },
        );
    }

    fn find_videos(&mut self, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        self.videos = Videos::Loading;
        self.trying = None;
        self.useless.clear();
        cx.notify();
        let videos = api::fork::canvas::videos(&client, &self.song);
        self.asking = cx.spawn(async move |sheet, cx| {
            let videos = videos.await;
            let _ = sheet.update(cx, |sheet, cx| {
                sheet.videos = videos.map_or(Videos::Failed, Videos::Ready);
                cx.notify();
            });
        });
    }

    fn pick_video(&mut self, video: String, cx: &mut Context<Self>) {
        let Some(client) = session::client(cx) else {
            return;
        };
        let picked = api::fork::canvas::pick_video(&client, &self.song, &video);
        self.trying = Some(video.clone());
        cx.notify();
        self.asking = cx.spawn(async move |sheet, cx| {
            let picked = picked.await;
            let _ = sheet.update(cx, |sheet, cx| {
                sheet.trying = None;
                match picked {
                    Ok(picked) if picked.makes_loop => {
                        sheet.videos = Videos::Closed;
                        sheet.read(cx);
                    }
                    Ok(_) => sheet.useless.push(video),
                    Err(_) => sheet.videos = Videos::Failed,
                }
                cx.notify();
            });
        });
    }

    fn sources(&self, canvas: &SongCanvas, cx: &Context<Self>) -> Vec<SheetSwitch> {
        let rows = canvas.sources.iter().map(|source| {
            let (sheet, id) = (cx.weak_entity(), source.id.clone());
            let info = if source.showing {
                t!(canvas_showing_now)
            } else {
                t!(canvas_source_off_info)
            };
            SheetSwitch::new(
                SharedString::from(format!("canvas-source-{id}")),
                source_name(&id),
                info,
                source.on,
                move |on, _, cx| {
                    let _ = sheet.update(cx, |sheet, cx| {
                        let change = |client: &Client, song: &str| {
                            api::fork::canvas::switch_source(client, song, &id, on)
                        };
                        sheet.change(change, cx);
                        // Ahead of the answer, or the switch would jump back for a moment.
                        let rows = sheet.canvas.iter_mut().flat_map(|it| &mut it.sources);
                        rows.filter(|row| row.id == id).for_each(|row| row.on = on);
                        cx.notify();
                    });
                },
            )
        });
        rows.collect()
    }

    fn parts(&self, canvas: &SongCanvas, cx: &Context<Self>) -> Choices {
        let chips = canvas.parts.iter().map(|&part| {
            let shows = canvas.part == Some(part);
            let id = SharedString::from(format!("canvas-part-{part}"));
            Chip::new(id, format_duration(part))
                .selected(shows)
                .on_click(cx.listener(move |sheet, _, _, cx| {
                    if !shows {
                        let pick = |client: &Client, song: &str| {
                            api::fork::canvas::pick_part(client, song, part)
                        };
                        sheet.change(pick, cx);
                    }
                }))
                .into_any_element()
        });
        Choices {
            title: t!(canvas_pick_part).into(),
            chips: chips.collect(),
        }
    }

    fn list(&self, current: Option<&str>, cx: &Context<Self>) -> Vec<AnyElement> {
        let note = |text: &'static str| {
            vec![
                Note {
                    text: text.into(),
                    side: 32.,
                }
                .into_any_element(),
            ]
        };
        let videos = match &self.videos {
            Videos::Closed => return Vec::new(),
            Videos::Loading => return vec![VideosLoading.into_any_element()],
            Videos::Failed => return note(t!(canvas_videos_failed)),
            Videos::Ready(videos) if videos.is_empty() => return note(t!(no_results_found)),
            Videos::Ready(videos) => videos,
        };
        let artwork = session::artwork(cx);
        let row = |video: &Video| {
            let (sheet, id) = (cx.weak_entity(), video.id.clone());
            let useless = self.useless.contains(&id);
            let shows = current == Some(id.as_str());
            let still = format!("https://i.ytimg.com/vi/{id}/mqdefault.jpg");
            VideoRow {
                id: format!("canvas-video-{id}").into(),
                picture: Picture::Remote(artwork.clone(), still.into()),
                title: video.title.clone().into(),
                note: if useless {
                    t!(canvas_video_no_loop).into()
                } else if shows {
                    t!(canvas_showing_now).into()
                } else {
                    let length = format_duration(video.seconds * 1000);
                    format!("{} · {length}", video.channel).into()
                },
                trying: self.trying.as_ref() == Some(&id),
                disabled: useless || shows || self.trying.is_some(),
                pick: Rc::new(move |_, cx| {
                    let _ = sheet.update(cx, |sheet, cx| sheet.pick_video(id.clone(), cx));
                }),
            }
            .into_any_element()
        };
        videos.iter().map(row).collect()
    }
}

impl Menu for SongCanvasSheet {
    fn dress(&self, sheet: Sheet, _: &App) -> Sheet {
        sheet.label(t!(canvas_on_this_song))
    }
}

impl Render for SongCanvasSheet {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        Artwork::begin(&session::artwork(cx), window, cx);
        let me = self.me;
        let mut sheet = div()
            .id("song-canvas-sheet")
            .child(SheetTitle::new(t!(canvas_on_this_song), move |_, cx| {
                me.close(cx)
            }));
        if let Some(canvas) = &self.canvas {
            sheet = sheet
                .children(self.sources(canvas, cx))
                .children((!canvas.parts.is_empty()).then(|| self.parts(canvas, cx)));
            if canvas.can_pick_video {
                sheet = sheet
                    .child(
                        SheetRow::new("canvas-pick-video", Icon::Movie, t!(canvas_pick_video))
                            .on_click(cx.listener(|sheet, _, _, cx| sheet.find_videos(cx))),
                    )
                    .children(self.list(canvas.video.as_deref(), cx));
            }
            sheet = sheet
                .children(canvas.can_reject.then(|| {
                    SheetRow::new("canvas-reject", Icon::MovieOff, t!(canvas_not_this_video))
                        .on_click(cx.listener(|sheet, _, _, cx| {
                            sheet.change(api::fork::canvas::reject, cx)
                        }))
                }))
                .children(canvas.can_reset.then(|| {
                    SheetRow::new("canvas-reset", Icon::RestartAlt, t!(canvas_reset_song)).on_click(
                        cx.listener(|sheet, _, _, cx| sheet.change(api::fork::canvas::reset, cx)),
                    )
                }));
        }
        sheet.child(end())
    }
}
